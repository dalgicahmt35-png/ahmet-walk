import copy
import json
import secrets
from pathlib import Path
from urllib.parse import quote

import httpx

VIDEO_EXTENSIONS = {".mp4", ".webm", ".mov", ".mkv"}


class ComfyUIClient:
    """ComfyUI API client for tokenized image-to-video API workflows."""

    def __init__(self, base_url: str, workflow_paths: dict[str, Path]):
        self.base_url = base_url.rstrip("/")
        self.workflow_paths = workflow_paths

    async def status(self) -> dict:
        workflow_state = {
            mode: path.is_file() for mode, path in self.workflow_paths.items()
        }
        try:
            async with httpx.AsyncClient(timeout=5.0) as client:
                response = await client.get(f"{self.base_url}/system_stats")
                response.raise_for_status()
                data = response.json()
            devices = data.get("devices", [])
            device = devices[0] if devices else {}
            device_type = str(device.get("type", "unknown")).lower()
            device_name = str(device.get("name", "unknown"))
            is_gpu = device_type in {"cuda", "rocm", "mps", "xpu"} or any(
                marker in device_name.lower()
                for marker in ("nvidia", "geforce", "radeon", "tesla", "gpu")
            )
            vram_total = device.get("vram_total")
            vram_free = device.get("vram_free")
            return {
                "available": True,
                "service": "ComfyUI",
                "device": device_name,
                "device_type": device_type,
                "gpu_available": is_gpu,
                "gpu_ready": is_gpu and all(workflow_state.values()),
                "vram_total_bytes": vram_total,
                "vram_free_bytes": vram_free,
                "workflows": workflow_state,
                "workflow_configured": all(workflow_state.values()),
                "message": (
                    "GPU ve workflow hazır."
                    if is_gpu and all(workflow_state.values())
                    else "ComfyUI bağlı ancak doğrulanmış GPU aygıtı veya workflow kurulumu eksik."
                ),
            }
        except (httpx.HTTPError, ValueError, TypeError):
            return {
                "available": False,
                "service": "ComfyUI",
                "gpu_available": False,
                "gpu_ready": False,
                "workflows": workflow_state,
                "workflow_configured": all(workflow_state.values()),
                "message": "ComfyUI sunucusuna ulaşılamıyor; GPU durumu doğrulanamadı.",
            }

    def load_workflow(self, mode: str) -> dict:
        path = self.workflow_paths[mode]
        if not path.is_file():
            raise FileNotFoundError(str(path))
        with path.open("r", encoding="utf-8") as file:
            workflow = json.load(file)
        if not isinstance(workflow, dict):
            raise ValueError("ComfyUI API workflow bir JSON nesnesi olmalıdır.")
        return copy.deepcopy(workflow)

    async def upload_image(self, image_bytes: bytes, filename: str) -> str:
        safe_name = Path(filename).name.replace('"', "")
        try:
            async with httpx.AsyncClient(timeout=60.0) as client:
                response = await client.post(
                    f"{self.base_url}/upload/image",
                    files={"image": (safe_name, image_bytes, "application/octet-stream")},
                    data={"overwrite": "true"},
                )
                response.raise_for_status()
                payload = response.json()
            name = payload.get("name")
            if not name:
                raise RuntimeError("ComfyUI yüklenen fotoğraf için dosya adı döndürmedi.")
            return str(name)
        except httpx.HTTPError as exc:
            raise RuntimeError(f"Fotoğraf ComfyUI sunucusuna yüklenemedi: {exc}") from exc

    @staticmethod
    def _replace_tokens(value, replacements):
        if isinstance(value, dict):
            return {key: ComfyUIClient._replace_tokens(item, replacements) for key, item in value.items()}
        if isinstance(value, list):
            return [ComfyUIClient._replace_tokens(item, replacements) for item in value]
        if isinstance(value, str):
            if value in replacements:
                return replacements[value]
            for token, replacement in replacements.items():
                value = value.replace(token, str(replacement))
            return value
        return value

    def prepare_workflow(
        self,
        workflow: dict,
        uploaded_image: str,
        prompt: str,
        duration_seconds: int,
        aspect_ratio: str,
        negative_prompt: str = "",
    ) -> dict:
        dimensions = {
            "9:16": (480, 832),
            "16:9": (832, 480),
            "1:1": (640, 640),
        }
        width, height = dimensions[aspect_ratio]
        replacements = {
            "__IMAGE__": uploaded_image,
            "__PROMPT__": prompt,
            "__NEGATIVE_PROMPT__": negative_prompt,
            "__SEED__": secrets.randbelow(2**32),
            "__FRAMES__": duration_seconds * 24 + 1,
            "__WIDTH__": width,
            "__HEIGHT__": height,
        }
        prepared = self._replace_tokens(workflow, replacements)
        serialized = json.dumps(prepared)
        remaining = [token for token in replacements if token in serialized]
        if remaining:
            raise ValueError(
                "Workflow içinde gerekli yer tutucular var ancak değiştirilemedi: "
                + ", ".join(remaining)
            )
        return prepared

    async def queue_workflow(self, workflow: dict) -> str:
        try:
            async with httpx.AsyncClient(timeout=30.0) as client:
                response = await client.post(
                    f"{self.base_url}/prompt",
                    json={"prompt": workflow},
                )
                response.raise_for_status()
                payload = response.json()
            prompt_id = payload.get("prompt_id")
            if not prompt_id:
                raise RuntimeError(f"ComfyUI kuyruk yanıtında prompt_id yok: {payload}")
            return str(prompt_id)
        except httpx.HTTPError as exc:
            detail = exc.response.text[:500] if exc.response is not None else str(exc)
            raise RuntimeError(f"ComfyUI üretim kuyruğu isteğini reddetti: {detail}") from exc

    async def get_job_result(self, prompt_id: str) -> dict:
        try:
            async with httpx.AsyncClient(timeout=15.0) as client:
                response = await client.get(f"{self.base_url}/history/{quote(prompt_id)}")
                response.raise_for_status()
                history = response.json()
            item = history.get(prompt_id)
            if not item:
                # ComfyUI keeps queued/running prompts outside /history. Check
                # its live queue before deciding whether a job has disappeared.
                async with httpx.AsyncClient(timeout=10.0) as client:
                    queue_response = await client.get(f"{self.base_url}/queue")
                    queue_response.raise_for_status()
                    queue_data = queue_response.json()
                running = queue_data.get("queue_running", [])
                pending = queue_data.get("queue_pending", [])
                if any(str(entry[1]) == prompt_id for entry in running if isinstance(entry, (list, tuple)) and len(entry) > 1):
                    return {"status": "running"}
                if any(str(entry[1]) == prompt_id for entry in pending if isinstance(entry, (list, tuple)) and len(entry) > 1):
                    return {"status": "queued"}
                return {
                    "status": "failed",
                    "error": "ComfyUI işi geçmişte veya etkin kuyrukta bulunamadı; oturum kapanmış ya da iş hata ile sonlanmış olabilir.",
                }
            status_data = item.get("status", {})
            status_text = str(status_data.get("status_str", "")).lower()
            if status_data.get("completed") is False and status_text in {"error", "failed"}:
                messages = status_data.get("messages", [])
                return {"status": "failed", "error": str(messages)[-1200:] if messages else "ComfyUI üretim hatası."}
            outputs = item.get("outputs", {})
            video = self._find_video(outputs)
            if video:
                return {"status": "completed", "video": video}
            if status_text in {"error", "failed"}:
                return {"status": "failed", "error": "ComfyUI üretimi hata ile sonlandırdı."}
            return {"status": "running"}
        except httpx.HTTPError as exc:
            raise RuntimeError(f"ComfyUI iş durumu okunamadı: {exc}") from exc

    @staticmethod
    def _find_video(value):
        if isinstance(value, dict):
            if value.get("filename") and Path(str(value["filename"])).suffix.lower() in VIDEO_EXTENSIONS:
                return {
                    "filename": str(value["filename"]),
                    "subfolder": str(value.get("subfolder", "")),
                    "type": str(value.get("type", "output")),
                }
            for item in value.values():
                found = ComfyUIClient._find_video(item)
                if found:
                    return found
        elif isinstance(value, list):
            for item in value:
                found = ComfyUIClient._find_video(item)
                if found:
                    return found
        return None

    async def download_output(self, output: dict):
        params = {
            "filename": output["filename"],
            "subfolder": output.get("subfolder", ""),
            "type": output.get("type", "output"),
        }
        try:
            async with httpx.AsyncClient(timeout=120.0) as client:
                response = await client.get(f"{self.base_url}/view", params=params)
                response.raise_for_status()
                media_type = response.headers.get("content-type", "video/mp4").split(";")[0]
                return response.content, output["filename"], media_type
        except httpx.HTTPError as exc:
            raise RuntimeError(f"Üretilen video indirilemedi: {exc}") from exc
