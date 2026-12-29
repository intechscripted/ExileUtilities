# Contributing to ExileUtilities

Bug reports, suggestions and source contributions are welcome.

## Reporting a bug

- Include the ExileUtilities version, Minecraft version, Fabric Loader and Fabric API versions, and whether Charted or Xaero's mods are installed.
- Describe what you expected, what happened, and the shortest steps to reproduce it.
- Include relevant screenshots or log excerpts if they help. Remove personal details, private chat, account identifiers, authentication tokens and local file paths before attaching anything publicly.
- For changes in MineBounds menus, wiki pages or events, describe what changed and when you observed it.

## Proposing a change

Open an issue describing the player problem and the proposed behaviour before making a large change. Keep contributions focused, preserve native Minecraft and server interactions, and do not add automated gameplay, exploits or data collection.

## Building and testing

Use [BUILDING.md](BUILDING.md) to build from source. Keep the source, player guide and release notes in sync. Run the available regression checks and verify affected behaviour in the game with and without the optional Charted and Xaero's integrations where applicable. Include a brief test summary with your pull request.

Do not commit game files, personal configuration, local caches, raw gameplay recordings, logs, tokens or third-party software binaries. Commit the tested release asset only as part of the maintainer's release process described in [RELEASING.md](RELEASING.md).

Contributions of original code are made under the repository's [MIT licence](LICENSE).
