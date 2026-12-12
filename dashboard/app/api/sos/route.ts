import { dashboardSnapshot, gatewaySnapshot, ingest, json, readJson, requireGateway, requireOrganizer, respond } from "@/lib/sos/server";

export const runtime = "nodejs";

export function GET(req: Request) {
  return respond(() => {
    requireOrganizer(req);
    return json(dashboardSnapshot());
  });
}

export function POST(req: Request) {
  return respond(async () => {
    const gateway = requireGateway(req);
    const result = ingest(gateway, await readJson(req));
    return json(gatewaySnapshot(result.data), result.created ? 201 : 200);
  });
}
