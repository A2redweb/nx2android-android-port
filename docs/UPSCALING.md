# FSR 1 EASU presentation upscaling

## What is implemented

nx2android integrates AMD FidelityFX Super Resolution 1 (FSR 1) Edge-Adaptive Spatial Upsampling (EASU) into the Vulkan presentation pass.

- The completed game image is sampled directly by a Vulkan fragment shader.
- EASU reconstructs the image while it is enlarged for presentation.
- The result is written directly to the swapchain image. There is no CPU readback.
- The existing overlay is drawn after EASU in the same dynamic-rendering scope.
- The native Vulkan linear blit remains the fallback if the GPU lacks the required dynamic-rendering path or any FSR Vulkan object cannot be created.
- FSR is enabled by default. On the current upstream renderer, the in-game Super resolution setting can turn it off.

The pinned legacy renderer receives the same EASU pipeline through the payload patcher. The patcher validates its source anchors and fails the porter setup rather than leaving a partial renderer if upstream changes unexpectedly.

## What EASU does not do

EASU is spatial reconstruction. It does not lower the game's internal render-target dimensions, reduce geometry or fragment work, or guarantee higher FPS. It can improve the appearance of an enlarged image and may add GPU work.

FSR 1's optional RCAS sharpening pass is not integrated. The current implementation is EASU only, and the app must not describe a sharpness control as active FSR sharpening.

## Compatibility and fallback

- EASU is used only when the output image is larger than the source image and the source is a single-sample, single-layer 2D image.
- The FSR pipeline is created for the active swapchain format.
- If descriptor creation, shader-module creation, pipeline creation, or source-image-view creation fails, the renderer permanently falls back to its native blit for that device session.
- Unsupported dynamic-rendering devices continue using the native presentation path.
- The DM_VK_SR=0 runtime override disables EASU for diagnostics.

## Internal resolution is separate

Do not treat presentation upscaling as internal-resolution scaling. Reducing game render-target dimensions requires understanding how each game uses colour and depth attachments, viewport and scissor state, post-processing, multisampling, copies, resolves, and fixed-resolution UI. Blindly shrinking every texture or framebuffer is unsafe.

Internal-resolution scaling must be investigated per verified game/render-target combination. A generic slider that does not change the game's render targets is misleading.

## Verification still required

CI validates the patch against both the pinned porter revision and current upstream, including shader compilation inputs and patch idempotency. Runtime image-quality and frame-time comparisons still need physical Vulkan devices, including representative Adreno and non-Adreno GPUs.
