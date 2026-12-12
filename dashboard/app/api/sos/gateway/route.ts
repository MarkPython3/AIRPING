import { confirmGatewayUpdate, gatewaySnapshot, gatewayUpdates, json, readJson, requireGateway, respond } from "@/lib/sos/server";

export function GET(req: Request) {
  return respond(() => json(gatewayUpdates(requireGateway(req)).map(gatewaySnapshot)));
}

export function POST(req: Request) {
  return respond(async () => {
    const gateway = requireGateway(req);
    const { id, revision } = await readJson(req);
    confirmGatewayUpdate(gateway, id, revision);
    return json({ confirmed: true });
  });
}
