import { changeIncident, json, readJson, requireLocal, requireSameOrigin, respond } from "@/lib/sos/server";

export function PATCH(req: Request, context: RouteContext<"/api/sos/[alertId]/status">) {
  return respond(async () => {
    requireSameOrigin(req);
    requireLocal(req);
    const { revision, action } = await readJson(req);
    return json(changeIncident((await context.params).alertId, revision, action));
  });
}
