# Automatic Vulkan driver selection

## Default behaviour

Auto mode detects the actual GLES renderer string from an EGL context on the Android device. It does not infer the GPU solely from the device model or SoC name.

- Adreno 6xx and 7xx: nx2android can install a verified Mesa Turnip build from the maintained community release catalogues.
- Other GPU families, unknown renderers, and unsupported Adreno generations: keep Android's vendor Vulkan driver.
- An inspected game profile that explicitly requests system Vulkan takes priority over Auto.
- An inspected game profile that explicitly requests Turnip uses the installed app-local Turnip library.

The driver is installed inside nx2android's private app-managed storage. Android's system Vulkan driver is never replaced.

## Automatic installation

On supported Adreno devices, the local service starts driver setup in the background after the porter configuration is available. It selects a recommended non-experimental catalogue asset, downloads it, checks its exact published size and SHA-256 digest, validates that the archive contains an arm64 ELF Vulkan library, and saves the installed path as the Turnip default.

If the catalogue is unavailable, the checksum is missing or incorrect, the archive is malformed, or the device is outside the verified support range, Auto falls back to Android vendor Vulkan. It does not install an unverified archive.

The Graphics page can also refresh the catalogue, show installed libraries, and retry automatic installation.

## Selection during a port

The default Auto profile chooses the verified installed Turnip library on supported Adreno 6xx/7xx devices. Explicit per-game system or Turnip profile rules remain authoritative. If automatic setup has not completed yet, the current port safely uses Android vendor Vulkan; subsequent ports can use Turnip after installation succeeds.

## Compatibility boundary

Turnip is not a universal replacement for vendor Vulkan. Mali, PowerVR, Adreno 8xx, and GPUs that cannot be positively identified remain on their Android vendor driver. This boundary is intentionally conservative and can be expanded only when a driver release documents support and the device family is validated.
