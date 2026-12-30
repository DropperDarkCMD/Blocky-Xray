# BlockyXray

Client-side block highlighter / X-ray for Fabric, Minecraft 1.21.11.

## Build
Needs JDK 21 and internet access.

    gradle wrapper --gradle-version 9.2.1     # once, with any recent Gradle installed
    ./gradlew build                           # Windows: gradlew.bat build

Or push the folder to a GitHub repository: the included workflow builds the jar
and attaches it to the run. Output: build/libs/BlockyXray-1.0.0.jar
Put it in `mods/` with Fabric Loader 0.18+ and Fabric API for 1.21.11.

## Use
- F6 toggle, F7 menu. Other keys are unbound; set them under Settings.
- /BlockyXray [toggle|enable|disable|reload|reset|allowserver]
- Add a block: F7 > Blocks > + Add Block > search > click > pick color (saved automatically).
- Single-player works out of the box. On multiplayer it stays off until you run
  `/BlockyXray allowserver`. Only do that where the rules permit X-ray.
- Config: config/blockyxray.json (a .bak is made if it is corrupted).

## Limits
- "Hide other blocks" uses vanilla chunk meshing. It will not work with Sodium,
  and some non-full blocks, fluids and block entities stay visible. Highlights
  do not depend on it.
- Range cannot exceed the chunks the server/client has loaded.
- Newer Minecraft (26.x) is unobfuscated and uses different names, so it needs a
  port; this jar is 1.21.11 only.
