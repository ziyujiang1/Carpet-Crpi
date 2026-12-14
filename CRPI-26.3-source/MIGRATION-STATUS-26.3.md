# Copper Golem-only source status

- Removed `fakeplayer/` and `replaybot/` modules, including FakePlayer API, ReplayBot, recording, TAS, bot commands and all associated mixins.
- Removed the `:fakeplayer` / `:replaybot` Gradle project declarations.
- Created standalone `:coppergolem` module.
- Retained copper-golem optimization classes and the 26.3 `TransportItemsBetweenContainers` mixin.
- Replaced the combined Carpet extension/settings entrypoint with a copper-golem-only extension and rules.
- Fabric metadata now declares only Fabric Loader, Minecraft, Carpet and Java requirements.

Source-only operation: no build or runtime verification performed.
