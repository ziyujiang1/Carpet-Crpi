# Build and runtime dependencies

This module is a Fabric mod for Minecraft 26.3 and Java 25.

| Dependency | Version | Purpose | Resolution |
|---|---|---|---|
| Minecraft | 26.3 | Game compile/runtime | Fabric Loom `minecraft` dependency |
| Fabric Loader | 0.20.1 | Fabric entrypoint and loader APIs | Fabric Maven |
| Fabric Carpet | 26.3 (`yt9oDFOj`) | Carpet extension, rules, settings and translations API | Modrinth Maven: `maven.modrinth:TQTTVgYE:yt9oDFOj` |
| Java | 25 | Compile and runtime toolchain | Local JDK / CI Temurin 25 |

For Minecraft 26.1+ (non-obfuscated versions), Fabric Loom uses standard `implementation` dependencies rather than legacy `modImplementation` configurations. Gradle resolves Carpet automatically from `https://api.modrinth.com/maven`; no manually downloaded JAR and no `libs/` folder are required. Carpet must still be installed on the game/server alongside this mod. No FakePlayer, ReplayBot, or bot-related prerequisite is required.

The project deliberately does not declare Fabric API because the retained source only uses Fabric Loader's `ModInitializer` entrypoint and Carpet APIs.
