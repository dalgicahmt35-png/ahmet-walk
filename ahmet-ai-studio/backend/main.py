from fastapi import FastAPI
from pydantic import BaseModel, Field

app = FastAPI(title="Ahmet AI Studio API", version="0.1.0")


class ProjectDraft(BaseModel):
    prompt: str = Field(min_length=1, max_length=700)
    duration_seconds: int = Field(ge=5, le=60)
    aspect_ratio: str = Field(pattern=r"^(9:16|16:9|1:1)$")


@app.get("/api/health")
def health():
    return {"status": "ok", "app": "Ahmet AI Studio", "version": "0.1.0"}


@app.post("/api/projects/validate")
def validate_project(project: ProjectDraft):
    """Validate project settings. Video generation is not connected yet."""
    return {
        "valid": True,
        "status": "draft_ready",
        "duration_seconds": project.duration_seconds,
        "aspect_ratio": project.aspect_ratio,
        "generation_available": False,
        "message": "Taslak doğrulandı. Video üretim motoru henüz bağlanmadı.",
    }
