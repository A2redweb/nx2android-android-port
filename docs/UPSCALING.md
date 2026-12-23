# Renderer upscaling

## Current status

The Tomodachi Android branch contains an AMD FidelityFX Super Resolution 1 (FSR 1) EASU patch for its pinned renderer. That patch does **not** apply cleanly to the older pinned renderer revision currently used by nx2android-mobile: its Vulkan presentation structure has changed, and the expected presentation push-constant structure is absent.

The FSR patch and unused shader assets were therefore deliberately not copied into this branch. Forcing the patch or weakening its validation would risk breaking the native renderer. Native Vulkan presentation remains unchanged.

## What presentation upscaling can and cannot do

FSR 1 EASU is a spatial reconstruction pass. If integrated correctly, it can improve the appearance of an already-rendered image when enlarging it. It does not reduce the dimensions of the game's render targets, geometry work, fragment shading, depth work, or intermediate render-target costs. It is not an FPS mode and may add GPU work.

A genuine renderer integration needs to match the exact Vulkan presentation structures and shader build pipeline in the pinned upstream revision. It must preserve the native presentation fallback if shader compilation or pipeline creation fails.

## Internal resolution is separate

Do not treat presentation upscaling as internal-resolution scaling. Reducing game render-target dimensions requires understanding how each game uses colour and depth attachments, viewport and scissor state, post-processing, multisampling, copies, resolves, and fixed-resolution UI. Blindly shrinking every texture or framebuffer is unsafe.

The renderer also has title-dependent mechanisms for games with explicit render-scale stubs or timestamp-driven dynamic-resolution controllers. Those mechanisms must only be enabled for games whose engine behaviour has been verified. A generic slider that does not affect a game's render targets is misleading.

## Safe implementation sequence

1. Rebase the EASU integration against the current pinned Vulkan presentation code rather than applying the Tomodachi branch's stale struct anchors.
2. Add the EASU shader and its licensed headers only when the patcher can validate every required source anchor.
3. Keep native presentation as a fallback for unsupported devices or failed pipeline creation.
4. Implement RCAS only as a separate, optional pass with a real connected sharpness control.
5. Investigate internal-resolution scaling only for verified game/render-target combinations.
6. Compare image quality and GPU frame time on representative Vulkan devices before making performance claims.

Until those steps are complete, the app should not advertise FSR, sharpening, or internal-resolution scaling as active features.
