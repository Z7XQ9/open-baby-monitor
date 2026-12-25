from fastapi import FastAPI, Response

SERVER_VERSION = "0.0.1"

app = FastAPI(
    title="Open Baby Monitor Server",
    version=SERVER_VERSION,
    docs_url=None,
    redoc_url=None,
    openapi_url=None,
)

@app.get("/health")
async def health(response: Response):
    response.headers["Cache-Control"] = "no-store"
    return {
        "status": "ok",
        "service": "open-baby-monitor",
        "version": SERVER_VERSION,
    }
