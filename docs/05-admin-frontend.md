# 5. Admin and rescue frontend

## Role

`rescue-panel` is the web interface for rescue-service operators and administrators. It displays incoming reports, allows status changes, supports operator broadcasts, manages templates and provides the Test Lab.

## Technology

| Area | Technology |
|---|---|
| Framework | Nuxt 4.6.1 |
| UI | Vue 3.5 |
| Language | TypeScript |
| State | Pinia |
| Components | PrimeVue 4.5 (Aura theme), PrimeIcons |
| Maps | Leaflet + `@vue-leaflet/vue-leaflet` |
| Styling | custom CSS + Tailwind module; Tailwind migration is partial |
| Linting | `@nuxt/eslint` |
| Rendering | SPA (`ssr: false`) |
| Dev server | Nuxt / Vite on port 3000 |
| Production | Nitro node-server container behind Caddy |

## Pages

| Route | Purpose |
|---|---|
| `/login` | Operator login |
| `/` | Events workspace: **Sent by me** operator alerts and **User reports** |
| `/emergencies/{id}` | Legacy redirect to the selected report |
| `/broadcast` | Compose and send an operator alert; preview phone/map; history |
| `/templates` | Template list |
| `/templates/new` | Create template |
| `/templates/{name}` | Edit/delete template |
| `/test-lab` | Run load tests and inspect history/results |

## Main components

- `EmergencyDetailPane` — report details, status timeline, files with AI moderation result, presigned attachments, map and status actions.
- `BroadcastDetailPane` — operator broadcast overview, delivery donut, target map, delivery timeline and counts.
- `BroadcastAreaMap` — Leaflet map with centre, radius circle and responsive dark/light tiles.
- `LocationMap` — geocoded view of a report address.
- `useApi` — `$fetch` wrapper with API base URL and Bearer token.
- `usePanelLocale` — English/Polish UI strings.
- `auth` store — token/user session in `localStorage`.

## Data flow

```text
Browser
  → https://panel.sensanotify.com/api/...
  → Caddy
  → api-gateway
  → target service
```

The API base is set by `NUXT_PUBLIC_API_BASE` (production: `https://panel.sensanotify.com/api`).

The panel does not call services directly. It uses the gateway for auth, users, emergencies, files, notifications, templates and Test Lab.

## Build and deployment

```bash
cd rescue-panel
npm install
npm run build
```

Production uses a multi-stage Dockerfile: Node builds `.output`, then the Nitro server runs `node .output/server/index.mjs` on port 3000. Caddy proxies `/` to the panel and `/api/*` to the gateway.

## Current UI state

- Dark rescue-console layout with sidebar, master/detail events workspace and account dialog.
- Operator broadcast panel with phone preview, map/radius control and delivery history.
- Test Lab with scenario presets, VU/duration inputs, switchable VU/RPS/Success/p95 chart and history.
- Templates CRUD.
- The Tailwind module is installed, but most legacy styling still lives in `app/assets/css/main.css`; a full migration is future work.
