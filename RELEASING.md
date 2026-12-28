# Preparing a release

ExileUtilities publishes a tested player JAR and its SHA-256 checksum as GitHub release assets. The GitHub Actions workflow prepares a **draft** only; publication is a maintainer decision.

## A new version

1. Use the existing repository working copy on the `main` branch. Update `src/main/resources/fabric.mod.json`, the player guide, README and `release/Release-notes.md`. Its first line must be `# ExileUtilities X.Y.Z`.
2. Build using [BUILDING.md](BUILDING.md), check the affected gameplay features and test optional Charted behaviour with and without Charted installed. Keep the release JAR that was actually tested.
3. Run `python tools/release_assets.py stage` from the root. It validates the JAR metadata and notes, stages the current player download and checksum in `release/`, and removes obsolete staged JARs. Run `python tools/release_assets.py check vX.Y.Z` with the actual version.
4. Commit and push the completed version to `main` (Git CLI, GitHub integration, or GitHub Desktop all work). Review the complete diff for personal information, local paths and unapproved media first. Version numbers must increase for every new public release.
5. Changes to the staged release files trigger **Prepare draft release** under GitHub Actions. You can also run it manually from the Actions page. It checks the supplied JAR and checksum, then creates a draft for the version with both download assets attached. An existing published release will never be overwritten.
6. In **Releases**, review the draft, its notes, source commit and the two attachments. Click **Publish release** only when ready. If a tag doesn't exist yet, GitHub creates it for the selected release commit.

The workflow also accepts a manually pushed matching `vX.Y.Z` tag. A tag must match the source metadata and staged JAR. A differing draft target is not overwritten automatically; review the draft before retrying.

## Routine updates

Normal documentation, preview and source-only commits do not need to trigger a release. Keep the tested binary and source version together. A public repository exposes committed files as soon as they reach `main`, even when a release is still a draft.

GitHub Actions must be enabled for this repository and the workflow must be allowed to write repository contents. No personal access token is required by the workflow; it uses the repository-scoped Actions token.
