"""Starts the server and plugs in every part. Nobody needs to edit this file.

A part is plugged in when its file exists in app/ and has a "router".
If it also has "async def background()", that runs for as long as the server runs.
"""
import asyncio
import importlib
import importlib.util
import logging
import uuid
from contextlib import asynccontextmanager
from types import ModuleType

from fastapi import Depends, FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from sqlalchemy import text
from sqlalchemy.orm import Session

from app.audit import current_request_id
from app.db import get_db

logger = logging.getLogger(__name__)

PART_MODULES = [
    "auth", "contact", "websocket",  # Part 1
    "incidents",  # Part 2
    "hospitals", "routing",  # Part 3
    "crew",  # Part 4
    "matching", "offers",  # Part 5
]


def load_parts() -> list[ModuleType]:
    """Skips a part that is not merged yet: no file, or a file with no router, such as an empty one.

    A mistake inside a file still stops the server.
    """
    found = [
        importlib.import_module(f"app.{name}")
        for name in PART_MODULES
        if importlib.util.find_spec(f"app.{name}")
    ]
    for part in found:
        if not hasattr(part, "router"):
            logger.warning("%s has no router yet, so it is skipped", part.__name__)
    return [part for part in found if hasattr(part, "router")]


parts = load_parts()


async def _run_background(part: ModuleType) -> None:
    try:
        await part.background()
    except Exception:
        logger.exception("background() in %s stopped", part.__name__)


@asynccontextmanager
async def lifespan(app: FastAPI):
    tasks = [asyncio.create_task(_run_background(part)) for part in parts if hasattr(part, "background")]
    yield
    for task in tasks:
        task.cancel()
    await asyncio.gather(*tasks, return_exceptions=True)


class RequestIdMiddleware:
    """Gives each request an id. log_event saves it, and the answer has it in X-Request-ID."""

    def __init__(self, app) -> None:
        self.app = app

    async def __call__(self, scope, receive, send) -> None:
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return
        request_id = str(uuid.uuid4())
        current_request_id.set(request_id)

        async def send_with_id(message) -> None:
            if message["type"] == "http.response.start":
                message["headers"] = [*message["headers"], (b"x-request-id", request_id.encode())]
            await send(message)

        await self.app(scope, receive, send_with_id)


app = FastAPI(
    title="FirstRight",
    description="Prototype. Does not replace 112, trained dispatchers, doctors or hospital beds.",
    lifespan=lifespan,
)
app.add_middleware(RequestIdMiddleware)


@app.exception_handler(RequestValidationError)
async def bad_request(request: Request, error: RequestValidationError) -> JSONResponse:
    """FastAPI normally sends the wrong value back. Here that could be a password or a phone."""
    detail = [
        {"loc": e["loc"], "msg": e["msg"].removeprefix("Value error, "), "type": e["type"]}
        for e in error.errors()
    ]
    return JSONResponse({"detail": detail}, status_code=422)


for part in parts:
    app.include_router(part.router)


@app.get("/health", tags=["Part 1: health"])
def health(db: Session = Depends(get_db)) -> dict[str, str]:
    db.execute(text("SELECT 1"))
    return {"status": "ok"}
