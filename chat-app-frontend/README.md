# Chat App Frontend

React + TypeScript single-page app, built with Vite.

This package uses **pnpm** only; `npm install` is blocked. Run `corepack enable` once if pnpm is not installed.

If you installed this package with npm before, delete `node_modules/` once before `pnpm install`. Leftover npm folders break the build.

## Commands

```sh
pnpm install            # install dependencies
pnpm dev                # dev server on http://localhost:3000, proxies to the backend on :9010
pnpm test               # tests in watch mode
pnpm test:run           # all tests once (same as make test)
pnpm typecheck          # TypeScript, strict mode
pnpm lint               # ESLint, including the React hooks rules
pnpm run build          # production build into build/
pnpm run build:spring   # build, then replace the old build in the backend's static/ folder
```

The dev server must run on port 3000, because the backend's CORS config only allows that port. It fails to start if the port is taken.
