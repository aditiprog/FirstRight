"""Live updates. A message holds only type and incident_id, never health data.

Works with one server process only.
"""
import asyncio
import logging
import uuid
from datetime import UTC, datetime

from fastapi import APIRouter, WebSocket, WebSocketDisconnect
from fastapi.concurrency import run_in_threadpool
from sqlalchemy import and_, or_, select
from sqlalchemy.orm import Session

from app.auth import read_token, user_from_token
from app.db import SessionLocal
from app.models import Incident, Role, User
from app.schemas import LiveEvent

logger = logging.getLogger(__name__)
router = APIRouter()

TOKEN_ENDED = 4401  # close code. The app gets a new token and connects again
SEND_TIMEOUT_SEC = 5


class LiveConnections:
    """Only the server's event loop changes this. notify() may read it from another thread."""

    def __init__(self) -> None:
        self._sockets: dict[uuid.UUID, set[WebSocket]] = {}
        self._loop: asyncio.AbstractEventLoop | None = None
        self._tasks: set[asyncio.Task] = set()

    def add(self, user_id: uuid.UUID, socket: WebSocket) -> None:
        self._loop = asyncio.get_running_loop()
        self._sockets.setdefault(user_id, set()).add(socket)

    def remove(self, user_id: uuid.UUID, socket: WebSocket) -> None:
        sockets = self._sockets.get(user_id, set())
        sockets.discard(socket)
        if not sockets:
            self._sockets.pop(user_id, None)

    def user_ids(self) -> list[uuid.UUID]:
        return list(self._sockets)

    def send(self, user_ids: list[uuid.UUID], message: str) -> None:
        """Safe to call from any thread. Does not wait."""
        if self._loop and not self._loop.is_closed():
            self._loop.call_soon_threadsafe(self._start_sending, user_ids, message)

    def _start_sending(self, user_ids: list[uuid.UUID], message: str) -> None:
        for user_id in user_ids:
            for socket in list(self._sockets.get(user_id, ())):
                task = asyncio.create_task(self._send_one(user_id, socket, message))
                self._tasks.add(task)
                task.add_done_callback(self._tasks.discard)

    async def _send_one(self, user_id: uuid.UUID, socket: WebSocket, message: str) -> None:
        try:
            await asyncio.wait_for(socket.send_text(message), SEND_TIMEOUT_SEC)
        except Exception:  # the phone is gone. It loads everything again when it reconnects
            self.remove(user_id, socket)


connections = LiveConnections()


def notify(db: Session, event_type: str, incident: Incident, vendor_id: uuid.UUID | None = None) -> None:
    """Call this after db.commit(). Tells dispatchers, the reporter, the crew and one vendor."""
    try:
        connected = connections.user_ids()
        if not connected:
            return
        who = [User.role == Role.DISPATCHER, User.id == incident.reporter_id]
        if incident.ambulance_id is not None:
            who.append(and_(User.role == Role.CREW, User.ambulance_id == incident.ambulance_id))
        if vendor_id is not None:
            who.append(User.id == vendor_id)
        user_ids = db.scalars(select(User.id).where(User.id.in_(connected), or_(*who))).all()
        message = LiveEvent(type=event_type, incident_id=incident.id).model_dump_json()
        connections.send(list(user_ids), message)
    except Exception:
        # The change is already saved. A missed message must not turn it into an error.
        logger.exception("Could not send a live update")


def _find_user_id(token: str) -> uuid.UUID | None:
    with SessionLocal() as db:
        user = user_from_token(db, token)
        return user.id if user else None


@router.websocket("/ws")
async def live_updates(socket: WebSocket) -> None:
    scheme, _, token = socket.headers.get("authorization", "").partition(" ")
    claims = read_token(token) if scheme.lower() == "bearer" else None
    user_id = await run_in_threadpool(_find_user_id, token) if claims else None
    if claims is None or user_id is None:
        await socket.close(code=1008)  # before accept, so the app sees HTTP 403
        return

    await socket.accept()
    connections.add(user_id, socket)
    seconds_left = (claims[1] - datetime.now(UTC)).total_seconds()
    try:
        async with asyncio.timeout(seconds_left):
            while True:
                await socket.receive_text()  # the app sends nothing. This notices when it leaves
    except TimeoutError:
        await socket.close(code=TOKEN_ENDED)
    except (WebSocketDisconnect, RuntimeError, KeyError):
        pass  # it left, a send noticed first that it left, or it sent bytes and not text
    finally:
        connections.remove(user_id, socket)
