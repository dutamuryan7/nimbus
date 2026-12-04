# Changelog

## 0.9.4

**New**
- Minecraft 26.1.2, for NeoForge and Fabric. Same features as the 26.2 version.
- VulkanMod (Fabric, 26.1.2): Nimbus draws the clouds instead of VulkanMod's own. Turn on Vanilla Clouds to get VulkanMod's clouds back.

**Known issues**
- Distant Horizons with a small LOD distance and no shader pack: the clouds can stop at a straight line near the horizon. With a shader pack, or a large Distant Horizons LOD distance, the clouds look normal.

## 0.9.3

**New**
- Fabric version. Nimbus now comes as two jars, one for NeoForge and one for Fabric. On Fabric, the settings button sits in Mod Menu (optional).
- Works with the Vulkan option in Minecraft 26.2. On NeoForge, Vulkan only starts with the early loading screen turned off (`earlyWindowControl = false` in config/fml.toml). That one is a NeoForge thing, not Nimbus.
- Distant Horizons: while Nimbus draws the clouds, the Distant Horizons clouds are hidden. Turn on Vanilla Clouds and they come back with your own Distant Horizons setting. Nimbus never writes to the Distant Horizons config.
- Distant Horizons: clouds now hide behind far terrain without a shader pack too, not only with one.
- Cloud Change is smoother. Cells now change one by one across the step instead of all at once.
- New default values for the three built-in presets.
- Menu buttons tick when you hover over them, and locked sliders or buttons play a short "can't" sound. You can turn this off with Hover Sounds (System).

**Fixed**
- The outline is equally bright over the sky and over other clouds.
- With a shader pack and Distant Horizons 3.4, the whole cloud turned into outline colour.
- The Speed label in the Preview bar was covered by the 1x button.
- Smaller hitch when you join a world: the cloud shaders are now compiled while the game loads, not on the first frame in a world.

**Known issues**
- Distant Horizons with a small LOD distance and no shader pack: the clouds can stop at a straight line near the horizon. With a shader pack, or a large Distant Horizons LOD distance, the clouds look normal.
