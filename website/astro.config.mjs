import sitemap from "@astrojs/sitemap";
import { defineConfig } from "astro/config";

export default defineConfig({
  site: "https://ok200.app",
  integrations: [
    sitemap({
      // These routes redirect to GitHub and are marked noindex.
      filter: (page) =>
        !["/feedback", "/suggestions"].includes(new URL(page).pathname),
    }),
  ],
  build: {
    format: "file",
  },
  trailingSlash: "never",
  server: {
    port: 3000,
    host: true,
  },
});
