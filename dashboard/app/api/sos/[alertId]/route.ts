import { findIncident, json, requireOrganizer, respond } from "@/lib/sos/server";

export function GET(req: Request, context: RouteContext<"/api/sos/[alertId]">) {
  return respond(async () => {
    requireOrganizer(req);
    return json(findIncident((await context.params).alertId));
  });
}
