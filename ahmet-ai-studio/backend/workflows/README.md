# ComfyUI workflow setup

This directory is reserved for an **API-format** ComfyUI workflow exported from a verified image-to-video graph.

Next integration steps:
1. Install ComfyUI on a Linux machine with a supported NVIDIA GPU.
2. Install the HunyuanVideo 1.5 image-to-video workflow and its exact model checkpoints.
3. Test a short 480p image-to-video render directly in ComfyUI.
4. Export the graph using ComfyUI's API format and save it as `hunyuan_i2v_api.json`.
5. Map the uploaded image, prompt, seed, and output settings to the correct node IDs before enabling queue submission.

Do not copy a normal UI workflow JSON here; the backend requires API-format workflow JSON. The generation endpoint intentionally remains disabled until a real workflow has been tested.
