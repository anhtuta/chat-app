import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { defineConfig } from "vitest/config";

const BACKEND_URL = "http://localhost:9010";

export default defineConfig({
  plugins: [react(), tailwindcss()],
  // sockjs-client expects Node's `global`, which browsers do not have.
  define: { global: "globalThis" },
  server: {
    // The backend's CORS config only allows port 3000, so fail instead of picking another port.
    port: 3000,
    strictPort: true,
    proxy: {
      "/api": { target: BACKEND_URL, changeOrigin: true },
      "/ws": { target: BACKEND_URL, changeOrigin: true, ws: true },
    },
  },
  build: { outDir: "build" },
  test: {
    environment: "jsdom",
    globals: true,
    include: ["src/**/*.test.{ts,tsx}"],
    setupFiles: "./src/setupTests.ts",
  },
});
