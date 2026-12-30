# Multiframe validation

The merge is implemented directly in Vulkan. The external numerical oracle is upstream release 1.4 at revision `39ce4aa`, with the two corrections recorded in `upstream_v2_reference.json`. A second full CPU implementation is intentionally not maintained.

Persist a burst with **Settings → Debug → Dump CRAW on Shutter**. The `.craw` file holds every frame losslessly with its capture metadata, and `tools/replay.py burst` reads it (older `.rzsl` bundles still replay). Golden and Vulkan runs should export identically named little-endian float32 checkpoints for flow, covariance, robustness, support, accumulation, and output.

Compare a candidate checkpoint directory with:

```sh
uv run --no-project tools/multiframe_validation/compare_checkpoints.py golden/manifest.json candidate/
```

The manifest owns per-stage absolute and RMSE tolerances. Final acceptance also requires same-burst inspection for ghosting, zipper artifacts, noise texture, detail, and highlight stability on the target device.
