# Chat App Frontend

React + TypeScript single-page app, built with Create React App.

This package uses **pnpm** only; `npm install` is blocked. Run `corepack enable` once if pnpm is not installed.

If you installed this package with npm before, delete `node_modules/` once before `pnpm install`. Leftover npm folders break the build.

## Commands

```sh
pnpm install            # install dependencies
pnpm start              # dev server on http://localhost:3000, proxies to the backend on :9010
pnpm test               # tests in watch mode
make test               # all tests once
pnpm run build          # production build into build/
pnpm run build:spring   # build, then copy into the backend's static/ folder
```
