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


## Dual-path consistency architecture (updated 2026-12-06)

The product has two distinct modes. Do not force one generative model to solve both.

### A. Human / character mode

Primary candidate: Wan-Animate (Wan 2.2 family).
- Inputs: identity/reference image plus a driving motion video or pose/face signals.
- The published method uses spatially aligned skeleton signals for body motion and implicit facial features for expression reenactment, with relighting for scene integration.
- This is a better fit for controllable human/character animation than a generic text-only image-to-video prompt.
- Official project: https://humanaigc.github.io/wan-animate/
- Research paper: https://arxiv.org/abs/2509.14055
- Before integration, verify the official model-weight repository, current license, dependencies, and VRAM requirements. Do not assume the project page itself is the model implementation.

Alternative/general motion generation: Wan VACE can accept controls such as depth, pose, sketch, optical flow, masks, and subject references. Use it when the task needs explicit spatial controls rather than direct performer-motion transfer.

### B. Object / machine mode

Use two sub-modes based on the source material:

1. **Exact engineering geometry:** If the user has CAD or a 3D file, use that as ground truth (STEP/STP, STL, OBJ, GLB/GLTF). Animate the actual model or its articulated parts. Do not reconstruct dimensions from a single photo and claim engineering accuracy.
2. **Photo-to-3D approximation:** For ordinary photos, evaluate SPAR3D and Microsoft TRELLIS as reconstruction candidates. SPAR3D supports point-cloud-guided single-image mesh reconstruction and offers a low-VRAM mode; TRELLIS can generate textured 3D representations and meshes. A single photo cannot reveal hidden/back surfaces exactly; generated unseen geometry must be treated as an estimate.

Official projects:
- SPAR3D: https://github.com/Stability-AI/stable-point-aware-3d
- TRELLIS: https://github.com/microsoft/TRELLIS

Hardware notes from the published repositories:
- SPAR3D reports about 10.5 GB VRAM by default and around 7 GB in low-VRAM mode, with slower inference.
- TRELLIS reports an NVIDIA GPU with at least 16 GB memory and Linux-tested setup.
- HunyuanVideo 1.5 reports 14 GB minimum NVIDIA VRAM with model offloading.
These are upstream project figures, not guarantees for every resolution, checkpoint, or runtime.

### C. Shared rendering and delivery

- ComfyUI for supported diffusion/video workflows.
- Blender for real 3D scene setup, rigging, part animation, camera, and rendering.
- FFmpeg for clip assembly, frame-rate normalization, audio, and MP4 export.
- FastAPI job manager for upload, queue, progress, and artifact retrieval.
- Preserve the source reference and provide a before/after identity or geometry review step.

### Accuracy policy

- Never promise pixel-perfect identity or exact geometry from a single image.
- For human identity, allow a reference image plus multiple views and motion-driving video to improve consistency.
- For machines, recommend CAD/3D source files for exact geometry and mechanical animation. Photo-derived meshes are visual approximations, not manufacturing-grade CAD.
- Use a short proof-of-quality clip (4–6 seconds) before spending compute on a longer video.
- Only enable a model after verifying its official weights, license, GPU requirements, and a reproducible test workflow.

## Current implementation status

The repository currently contains the web prototype, FastAPI starter endpoints, and ComfyUI status client. The human and object model integrations above are documented architecture candidates, not installed or running engines. No GPU runtime or hosted service has been provisioned.


## Galaxy A17 mobile-first and remote-compute workflow

The Android phone is the control panel; the PC is the inference workstation. The mobile browser UI should remain lightweight and responsive.

### Remote access design

- Preferred first setup: Tailscale on the PC and Galaxy A17, both signed into the same private tailnet.
- Bind the FastAPI service to the PC's Tailscale interface or localhost behind a local reverse proxy; do not expose the API or ComfyUI port directly to the public internet.
- Access the app from the phone using the PC's private Tailscale address and configured app port.
- Keep ComfyUI reachable only from the backend / trusted private network. Do not expose ComfyUI's port to the internet.
- Use an authentication layer for the app before enabling remote uploads or job controls. Add per-user access, upload limits, and job ownership checks.
- For access when the PC is asleep or powered off, the app cannot generate. The PC must be awake, connected, and the inference service running.
- A secure tunnel alternative may be considered later, but only with authentication and HTTPS; avoid unauthenticated public tunnels.

### Mobile UX requirements

- Mobile-first layout suitable for Galaxy A17 portrait screen.
- Large touch targets, simple photo picker, upload progress, generation queue, estimated stage/status labels, and clear download/share actions.
- Do not claim precise remaining time until benchmark data exists.
- Show PC connection state and GPU engine state separately.
- Provide clear errors if PC is offline, GPU memory is insufficient, or a model/workflow is missing.

### Setup order

1. Install the mobile UI and API on the PC.
2. Connect the PC and phone through Tailscale private networking.
3. Verify phone-to-PC health endpoint access.
4. Add login/authentication and secure upload limits.
5. Only then enable model execution and remote job submission.
