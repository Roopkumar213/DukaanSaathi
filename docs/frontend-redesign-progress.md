# Retail redesign

## Second pass
Branch feature/saathi-studio-221226 preserves the active checkout separately from divergent master. Includes previously uncommitted frontend work.

- [x] Generate secondary models with the same Blender command substituting counter.py. Seven clips including BASKET. Store static. Authentication uses mic, demo tabs use printer, shelf, ledger, phone and terminal. Basket exported only.
- [x] node --test Frontend/tests/assets.test.mjs passed 8 Three loader tests. Store 40392 triangles. Mic 27720, shelf 9000 and basket 9300 exceed 500 KB each. No compression pass yet.
- [x] Reports from loaded sales, dashboard setup actions, neutral sidebar, shared workspace styling, voice shader update. TypeScript and Vite passed. Three 589.14 kB / 146.06 gzip.
- [ ] Store clips, cinematic scroll, material refinements, secondary visual reviews, mobile and business workflow tests, full route redesign, localization and accessibility review still pending. Screenshots are first pass only.

## First pass
Desktop Edge baseline before.png (dev), after.png (preview, 1366×900). Inspected after and Cycles render. Browser lighting is flatter, packaging repetitive. No mobile or signed-in verification yet.

App.tsx selects pages/Studio.tsx with studio.css and deferred studioView.ts. Aurora.tsx brand and Dashboard.tsx header/metrics changed. Prior Landing.tsx retained to preserve uncommitted work. Public examples are isolated. English copy still needs localization.

Original generated geometry and materials, no downloaded textures or HDRIs. Store GLB 2936404 bytes, studio.webp 70396 bytes. No clips yet. MCP tool discovery and live read succeeded via uvx. Background Blender produced assets independently.

From latest-master run portable blender.exe --background --factory-startup --python assets/blender/scripts/shop.py to regenerate source/shop.blend and public assets (overwrites generated outputs). Run npm.cmd --prefix Frontend run dev or npm.cmd --prefix Frontend run build. TypeScript and Vite passed, Three chunk 576.38 kB / 142.91 gzip. No dependency changes. Unchecked groups below include partial work.
- [x] Active Vite checkout latest-master, dirty master. Preserve working files. MCP tools/list and get_scene_info via uvx, loopback Cube scene.
- [ ] Baselines, brand, theme, localization, accessibility
- [ ] Store, microphone, POS, printer, ledger, phone, shelf, basket
- [ ] Store open/idle, microphone, selection, receipt, ledger, payment, inventory clips, renders and budgets
- [ ] Landing, login, registration, privacy, terms
- [ ] Header, sidebar, mobile nav, search, toast, shared forms
- [ ] Dashboard, sales, receipt, inventory, product detail/create, khata, customer, payments, assistant, activity, settings, reports
- [ ] Build, browser tests, Lighthouse, three visual reviews
