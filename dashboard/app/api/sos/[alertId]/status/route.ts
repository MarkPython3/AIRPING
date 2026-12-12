import { changeIncident, json, readJson, requireOrganizer, requireSameOrigin, respond } from "@/lib/sos/server";

export function PATCH(req: Request, context: RouteContext<"/api/sos/[alertId]/status">) {
  return respond(async () => {
    requireSameOrigin(req);
    requireOrganizer(req);
    const { revision, action } = await readJson(req);
    return json(changeIncident((await context.params).alertId, revision, action));
  });
}
