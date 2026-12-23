# Renderer upscaling

## Status

The Android patcher bundles AMD FidelityFX Super Resolution 1 (FSR 1) EASU and replaces the legacy presentation fragment shader in the shared Vulkan renderer. EASU reconstructs the already-rendered game image when the presentation pass enlarges it. The native Vulkan presentation path remains the fallback if the upscaling pipeline cannot be created.

The optional RCAS sharpening pass is not implemented. A saved sharpness preference must not be presented as active sharpening until that pass is connected.

## What EASU does

- Runs in the shared Vulkan presentation pass.
- Samples the completed game image and reconstructs it for the destination rectangle.
- Avoids CPU readback.
- Does not change the dimensions of the game's render targets.
- Does not reduce geometry, fragment shading, depth, or intermediate render-target work.

FSR 1 EASU is spatial upscaling. It does not use motion vectors or temporal history. It can improve the appearance of an enlarged image, but it is not an FPS mode and may add GPU work.

## Internal resolution is separate

Do not treat presentation upscaling as internal-resolution scaling. Reducing game render-target dimensions requires understanding how each game uses colour and depth attachments, viewport and scissor state, post-processing, multisampling, copies, resolves, and fixed-resolution UI. Blindly shrinking every texture or framebuffer is unsafe.

The renderer also has title-dependent mechanisms for games with explicit render-scale stubs or timestamp-driven dynamic-resolution controllers. Those mechanisms must only be enabled for games whose engine behaviour has been verified. A generic slider that does not affect a game's render targets is misleading.

## Conservative behaviour

- Keep native presentation as a reliable fallback.
- Do not advertise FPS gains from EASU.
- Keep sharpening disabled until RCAS is implemented and verified.
- Validate image quality, UI sharpness, depth effects, transparency, and frame pacing on physical Vulkan devices.
- Record GPU frame time and image-quality comparisons before claiming a performance benefit.

## Next graphics milestones

1. Complete RCAS as an optional second pass and connect its sharpness control.
2. Add bounded renderer diagnostics for render-pass and timestamp investigation.
3. Investigate internal-resolution scaling only for verified game/render-target combinations.
4. Compare native presentation and EASU on representative Adreno and Xclipse devices.
