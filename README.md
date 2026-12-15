# Aeronautics x FWA compat

Client-side compatibility mod that makes [Fancy World Animations](https://modrinth.com/mod/fancy-world-animations)
(FWA) animate blocks that are part of a [Sable](https://modrinth.com/mod/sable) sub-level
(the physics contraptions used by Create: Aeronautics).

* Minecraft **1.21.1**
* NeoForge **21.1.222+**
* Requires **Fancy World Animations 1.3.10+** and **Sable 2.0.6+** (Create: Aeronautics)

## Why it is needed

Sable moves contraptions into dedicated *plot* chunks that sit roughly 160,000 blocks
away from the real world, then draws them at the contraption's pose.

FWA stores animations for the block position it is notified about. Two problems follow:

1. When a block inside a contraption changes, FWA's render-distance gate compares the
   real camera position with the plot position. The plot is far beyond the hard limit,
   so FWA silently drops the animation.
2. Plot animations that do get created are never ticked or drawn: FWA's own render loop
   frustum-culls whole plot sections because they are millions of blocks away.

This mod fixes both without modifying FWA or Sable.

## How it works

* `FancyWorldAnimationsClientMixin` spoofs `Camera.getPosition()` while FWA handles a
  block update, but only when the updated block lives inside a Sable plot. Animations are
  therefore created exactly as usual and stay in FWA's animation map, which keeps FWA's
  `RenderChunkRegion` hook hiding the original block.
* `SubLevelAnimationRenderer` runs after FWA's own render pass, picks up the plot
  animations from FWA's map, mirrors FWA's tick/removal/dirty life cycle and draws each
  animation at the sub-level's interpolated render pose
  (`world = pose.position() + R * (plotPos - pose.rotationPoint())`, matching Sable).
* `AnimationLightMixin` samples light at the plot position and applies Sable's sky-light
  scaling so animations do not glow inside an enclosed contraption.
* `VanillaSingleSubLevelRenderDataMixin` hides the original block for one-block
  contraptions, which bypass FWA's chunk-region hook.

## Building

The repository ships with a ModDevGradle setup (`./gradlew build`), but the mod can also
be built without Gradle:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/build.ps1
```

The script compiles the sources with `javac` against the jars in `libs/` (FWA and Sable
from your instance, plus NeoForge from a local ModDevGradle cache) and writes
`build/libs/aeronautics-fwa-compat-1.0.0.jar`.

To refresh the reference jars, copy `fwa+...jar` and `sable-neoforge-...jar` into
`libs/fwa.jar` and `libs/sable.jar`. `tools/build.ps1` extracts the jarjar'd
`sable-companion` jar automatically on the first run; if you replace `libs/sable.jar`,
delete `libs/sable-companion.jar` and extract it again.

## Installing

Drop the built jar into the instance's `mods` folder. The mod is client-only and can be
added to an existing world; no server installation is required.
