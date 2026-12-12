import { changeIncident, json, readJson, requireOrganizer, requireSameOrigin, respond } from "@/lib/sos/server";

export function POST(req: Request, context: RouteContext<"/api/sos/[alertId]/acknowledge">) {
  return respond(async () => {
    requireSameOrigin(req);
    requireOrganizer(req);
    const { revision } = await readJson(req);
    return json(changeIncident((await context.params).alertId, revision, "ACKNOWLEDGE"));
  });
}
