import os
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field
from video_engine import ComfyUIClient

app = FastAPI(title="Ahmet AI Studio API", version="0.2.0")
comfy = ComfyUIClient(
    base_url=os.getenv("COMFYUI_URL", "http://127.0.0.1:8188"),
    workflow_path=os.getenv("COMFYUI_WORKFLOW", "workflows/hunyuan_i2v_api.json"),
)


class ProjectDraft(BaseModel):
    prompt: str = Field(min_length=1, max_length=1200)
    duration_seconds: int = Field(ge=5, le=60)
    aspect_ratio: str = Field(pattern=r"^(9:16|16:9|1:1)$")


@app.get("/api/health")
def health():
    return {"status": "ok", "app": "Ahmet AI Studio", "version": "0.2.0"}


@app.get("/api/models")
def model_profiles():
    return {
        "recommended": "hunyuanvideo-1.5-i2v",
        "fallback": "wan-2.2",
        "note": "Model weights are open to download subject to each model's license. Local GPU compute is still required.",
        "profiles": [
            {
                "id": "hunyuanvideo-1.5-i2v",
                "name": "HunyuanVideo 1.5 Image-to-Video",
                "role": "quality-first candidate",
                "minimum_vram_gb": 14,
                "resolution_target": "480p first; upscale after generation",
                "license": "Tencent Hunyuan Community License; review its terms before use",
            },
            {
                "id": "wan-2.2",
                "name": "Wan 2.2",
                "role": "alternative image-to-video model",
                "minimum_vram_gb": None,
                "resolution_target": "depends on selected checkpoint and quantization",
                "license": "check the exact checkpoint license",
            },
        ],
    }


@app.get("/api/engine/status")
async def engine_status():
    return await comfy.status()


@app.post("/api/projects/validate")
def validate_project(project: ProjectDraft):
    return {
        "valid": True,
        "status": "draft_ready",
        "duration_seconds": project.duration_seconds,
        "aspect_ratio": project.aspect_ratio,
        "generation_available": False,
        "message": "Taslak doğrulandı. Video motorunu etkinleştirmek için ComfyUI, model ağırlıkları ve I2V workflow dosyası kurulmalıdır.",
    }


@app.post("/api/projects/submit")
async def submit_project(project: ProjectDraft):
    status = await comfy.status()
    if not status["available"]:
        raise HTTPException(
            status_code=503,
            detail="Yerel ComfyUI motoru bağlı değil. Önce GPU sunucusunu ve modeli kurmalıyız.",
        )
    raise HTTPException(
        status_code=501,
        detail="Motor bağlantısı algılandı; seçilen model için doğrulanmış image-to-video workflow henüz eklenmedi.",
    )
