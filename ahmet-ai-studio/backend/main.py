import os
import uuid
from pathlib import Path
from typing import Literal

from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse, Response
from pydantic import BaseModel, Field

from video_engine import ComfyUIClient

ROOT = Path(__file__).resolve().parent
app = FastAPI(title="Ahmet AI Studio API", version="0.4.0")
allowed_origins = [item.strip() for item in os.getenv("ALLOWED_ORIGINS", "").split(",") if item.strip()]
if allowed_origins:
    app.add_middleware(
        CORSMiddleware,
        allow_origins=allowed_origins,
        allow_credentials=False,
        allow_methods=["GET", "POST"],
        allow_headers=["Content-Type"],
    )

comfy = ComfyUIClient(
    base_url=os.getenv("COMFYUI_URL", "http://127.0.0.1:8188"),
    workflow_paths={
        "human": ROOT / os.getenv("HUMAN_WORKFLOW", "workflows/human_i2v_api.json"),
        "object": ROOT / os.getenv("OBJECT_WORKFLOW", "workflows/object_i2v_api.json"),
    },
)
jobs: dict[str, dict] = {}
MAX_IMAGE_BYTES = 15 * 1024 * 1024


class ProjectDraft(BaseModel):
    prompt: str = Field(min_length=1, max_length=1000)
    duration_seconds: int = Field(ge=5, le=60)
    aspect_ratio: str = Field(pattern=r"^(9:16|16:9|1:1)$")
    mode: Literal["human", "object"] = "human"


@app.get("/api/health")
def health():
    return {"status": "ok", "app": "Ahmet AI Studio", "version": "0.4.0"}


@app.get("/api/models")
def model_profiles():
    return {
        "recommended_human": "wan2.2-ti2v-5b-general-i2v",
        "recommended_object": "wan2.2-ti2v-5b-general-i2v",
        "cinematic_candidate": "hunyuanvideo-1.5-i2v",
        "note": "Both modes currently use the included Wan 2.2 TI2V 5B general image-to-video workflow. Wan-Animate and CAD/Blender exact-geometry paths are not yet integrated. The Colab notebook installs the model weights.",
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
        "mode": project.mode,
    }


@app.post("/api/jobs")
async def create_job(
    image: UploadFile = File(...),
    prompt: str = Form(..., min_length=1, max_length=1000),
    mode: Literal["human", "object"] = Form("human"),
    duration_seconds: int = Form(5, ge=5, le=60),
    aspect_ratio: Literal["9:16", "16:9", "1:1"] = Form("9:16"),
    negative_prompt: str = Form("", max_length=1000),
):
    if duration_seconds != 5:
        raise HTTPException(
            status_code=422,
            detail="İlk kalite testi 5 saniye ile sınırlı. Uzun videoları kısa sahneleri birleştirerek sonraki sürümde açacağız.",
        )
    if image.content_type not in {"image/jpeg", "image/png", "image/webp"}:
        raise HTTPException(status_code=415, detail="Yalnızca JPG, PNG veya WEBP yükleyebilirsin.")

    image_bytes = await image.read()
    if not image_bytes or len(image_bytes) > MAX_IMAGE_BYTES:
        raise HTTPException(status_code=413, detail="Fotoğraf boş veya 15 MB sınırından büyük.")

    engine = await comfy.status()
    if not engine["available"]:
        raise HTTPException(status_code=503, detail="Video üretim bilgisayarı şu anda çevrimdışı veya ComfyUI çalışmıyor.")
    if not engine.get("gpu_available", False):
        raise HTTPException(status_code=503, detail="ComfyUI bağlı ancak GPU algılanmadı. Wan 2.2 üretimi için GPU destekli bir sunucu gerekiyor; CPU ile üretim başlatılmadı.")
    if not engine.get("workflows", {}).get(mode, False):
        raise HTTPException(
            status_code=503,
            detail=f"{mode} modu için doğrulanmış ComfyUI workflow dosyası henüz kurulmadı.",
        )

    try:
        workflow = comfy.load_workflow(mode)
        uploaded_name = await comfy.upload_image(image_bytes, image.filename or "source.png")
        workflow = comfy.prepare_workflow(
            workflow=workflow,
            uploaded_image=uploaded_name,
            prompt=prompt.strip(),
            duration_seconds=duration_seconds,
            aspect_ratio=aspect_ratio,
            negative_prompt=negative_prompt.strip(),
        )
        prompt_id = await comfy.queue_workflow(workflow)
    except FileNotFoundError:
        raise HTTPException(status_code=503, detail="Seçilen üretim workflow dosyası bulunamadı.")
    except ValueError as exc:
        raise HTTPException(status_code=422, detail=str(exc))
    except RuntimeError as exc:
        raise HTTPException(status_code=502, detail=str(exc))

    job_id = str(uuid.uuid4())
    jobs[job_id] = {
        "job_id": job_id,
        "prompt_id": prompt_id,
        "mode": mode,
        "status": "queued",
        "prompt": prompt.strip(),
        "duration_seconds": duration_seconds,
        "aspect_ratio": aspect_ratio,
    }
    return {"job_id": job_id, "status": "queued", "message": "İş ComfyUI kuyruğuna eklendi."}


@app.get("/api/jobs/{job_id}")
async def get_job(job_id: str):
    job = jobs.get(job_id)
    if not job:
        raise HTTPException(status_code=404, detail="Üretim işi bulunamadı veya sunucu yeniden başlatıldı.")
    try:
        result = await comfy.get_job_result(job["prompt_id"])
    except RuntimeError as exc:
        raise HTTPException(status_code=502, detail=str(exc))
    if result["status"] == "completed":
        job["status"] = "completed"
        job["video"] = result["video"]
    elif result["status"] == "failed":
        job["status"] = "failed"
        job["error"] = result.get("error", "ComfyUI üretimi tamamlayamadı.")
    else:
        job["status"] = result["status"]
    return {
        "job_id": job_id,
        "status": job["status"],
        "video_url": f"/api/jobs/{job_id}/video" if job.get("video") else None,
        "message": (
            "Video hazır." if job["status"] == "completed"
            else job.get("error", "İş kuyrukta bekliyor." if job["status"] == "queued" else "Video hazırlanıyor.")
        ),
    }


@app.get("/api/jobs/{job_id}/video")
async def download_job_video(job_id: str):
    job = jobs.get(job_id)
    if not job or not job.get("video"):
        raise HTTPException(status_code=404, detail="Video henüz hazır değil.")
    try:
        video_bytes, filename, media_type = await comfy.download_output(job["video"])
    except RuntimeError as exc:
        raise HTTPException(status_code=502, detail=str(exc))
    safe_name = Path(filename).name or "ahmet-ai-video.mp4"
    return Response(
        content=video_bytes,
        media_type=media_type,
        headers={"Content-Disposition": f'inline; filename="{safe_name}"'},
    )


# Serve the mobile PWA from the same origin as the API so uploads do not
# require permissive cross-origin settings. Only explicit public files are exposed.
WEB_ROOT = ROOT.parent


@app.get("/", include_in_schema=False)
def mobile_app():
    return FileResponse(WEB_ROOT / "index.html")


@app.get("/style.css", include_in_schema=False)
def mobile_styles():
    return FileResponse(WEB_ROOT / "style.css", media_type="text/css")


@app.get("/app.js", include_in_schema=False)
def mobile_script():
    return FileResponse(WEB_ROOT / "app.js", media_type="application/javascript")


@app.get("/manifest.webmanifest", include_in_schema=False)
def mobile_manifest():
    return FileResponse(WEB_ROOT / "manifest.webmanifest", media_type="application/manifest+json")


@app.get("/icon.svg", include_in_schema=False)
def mobile_icon():
    return FileResponse(WEB_ROOT / "icon.svg", media_type="image/svg+xml")


@app.get("/sw.js", include_in_schema=False)
def mobile_service_worker():
    return FileResponse(WEB_ROOT / "sw.js", media_type="application/javascript")
