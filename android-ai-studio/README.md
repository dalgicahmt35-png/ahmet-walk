# Ahmet AI Studio Android wrapper

This Android app bundles the Ahmet AI Studio web interface inside a native WebView APK. The HTML, CSS and JavaScript are copied into Android assets by the GitHub Actions workflow.

## Build
Run the GitHub Actions workflow **Ahmet AI Studio Android APK** on branch `ahmet-ai-studio`. Download the artifact named `Ahmet-AI-Studio-Android-APK`.

## Important
The APK packages the interface and supports selecting a photo from Android storage. Actual image-to-video generation still requires a reachable API server and a GPU-backed ComfyUI video engine; this Android wrapper does not contain or run the AI model locally.
