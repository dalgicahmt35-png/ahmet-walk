# Video engine strategy

## Goal

Build the best practical free-to-run image-to-video pipeline, with no paid generation API in the default architecture.

## Model candidates

### Primary quality candidate: HunyuanVideo 1.5 I2V
- Official project provides image-to-video checkpoints and inference code.
- Official repository states a 14 GB minimum NVIDIA VRAM requirement with model offloading.
- Start with the 480p image-to-video checkpoint and a short clip; upscale only after motion is accepted.
- License: Tencent Hunyuan Community License. Read the current terms carefully, especially before commercial deployment.

Official source: https://github.com/Tencent-Hunyuan/HunyuanVideo-1.5

### Alternative: Wan 2.2
- Keep as an alternative model family in case it performs better for a particular image, motion prompt, or available GPU.
- Choose a specific checkpoint only after checking its official model card, license, and VRAM requirements.

Official ComfyUI support: https://github.com/Comfy-Org/ComfyUI

## Runtime architecture

- ComfyUI: local inference server and node-based model runtime.
- FastAPI: application API and job orchestration.
- FFmpeg: concatenate approved short clips, normalize frame rate/audio, and export MP4.
- Frontend: upload image, describe motion, choose aspect ratio and duration, inspect job state, download result.

## Free-use reality

- Model code and weights may be downloadable at no cost, subject to license terms.
- Rendering still consumes GPU time, electricity, RAM, storage, and bandwidth.
- A phone is the control interface, not the practical device for running these large models.
- A free hosted notebook or GPU quota may be used for experiments if its current terms allow it, but it cannot be promised as an always-on, unlimited production server.
- Never send private photos to an untrusted free hosting service. Prefer local inference for sensitive images.

## Quality workflow

1. Generate a 4–6 second 480p image-to-video test.
2. Review identity consistency, hands, face, object geometry, and motion.
3. Adjust prompt, seed, and motion strength; regenerate only when needed.
4. Produce several short shots for a longer story rather than requesting one long unstable generation.
5. Use frame interpolation and upscaling only after selecting good source shots.
6. Join clips with FFmpeg and export a 60-second MP4.

## Current implementation status

- The frontend is a prototype; it does not yet generate video.
- FastAPI now exposes model profiles and a ComfyUI connection status endpoint.
- The generation endpoint deliberately refuses to run until a tested API-format ComfyUI workflow and model runtime are installed.
- No GPU server is provisioned by this repository.
