import json
from pathlib import Path
import httpx


class ComfyUIClient:
    """Small async client for a self-hosted ComfyUI instance."""

    def __init__(self, base_url: str, workflow_path: str):
        self.base_url = base_url.rstrip("/")
        self.workflow_path = Path(workflow_path)

    async def status(self) -> dict:
        try:
            async with httpx.AsyncClient(timeout=5.0) as client:
                response = await client.get(f"{self.base_url}/system_stats")
                response.raise_for_status()
                data = response.json()
            return {
                "available": True,
                "service": "ComfyUI",
                "base_url": self.base_url,
                "workflow_configured": self.workflow_path.is_file(),
                "device": data.get("devices", [{}])[0].get("name", "unknown")
                if data.get("devices") else "unknown",
            }
        except (httpx.HTTPError, ValueError):
            return {
                "available": False,
                "service": "ComfyUI",
                "base_url": self.base_url,
                "workflow_configured": self.workflow_path.is_file(),
                "message": "ComfyUI sunucusuna ulaşılamıyor.",
            }

    def load_workflow(self) -> dict:
        if not self.workflow_path.is_file():
            raise FileNotFoundError(
                f"ComfyUI API workflow not found: {self.workflow_path}"
            )
        with self.workflow_path.open("r", encoding="utf-8") as file:
            workflow = json.load(file)
        if not isinstance(workflow, dict):
            raise ValueError("Workflow must be a JSON object.")
        return workflow
