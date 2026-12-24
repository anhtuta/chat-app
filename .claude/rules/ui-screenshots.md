---
paths:
  - "chat-app-frontend/src/**"
---

# UI screenshots

Every change that alters what the UI looks like gets before and after screenshots. This covers layout, styles, copy and new or removed controls. Refactors that leave the screen identical don't need them.

- **Before:** run the capture before your first edit to the frontend, from the code as it is.
- **After:** run it again once the change works, with the same screens and the same theme.
- **How:** from `e2e/`, `pnpm screenshot --prefix <prefix> --stage before|after --screens <names> [--theme <id>]`. The screens are listed in `e2e/scripts/screenshot.ts`. Capture only the screens the change affects. If one isn't listed, add it to `SCREENS` in the same change.
- **Where:** the script writes `docs/records/photo/<prefix>_<screen>_<stage>.png`. Make the prefix the record number plus the phase when the change belongs to a record (`55_3`), and a short kebab-case name otherwise. Images under `docs/` are stored with Git LFS (`.gitattributes`). Commit the screenshots with the change.
- **App not running:** the script needs the app with seeded data (`make run.local`, or `make run.be` with `pnpm dev` and `E2E_BASE_URL`). If you can't start it, say so before editing and ask. Don't skip the screenshots silently.
- **Pull requests:** add the screenshots to the PR description only when the branch already has an open PR or the user asks you to open one. Use a table with one row per screen and Before and After columns. Link each image at a fixed commit, `https://github.com/anhtuta/chat-app/blob/<commit-sha>/docs/records/photo/<file>.png?raw=true`, so later pushes don't change what reviewers see. Don't open a PR just to show screenshots.
