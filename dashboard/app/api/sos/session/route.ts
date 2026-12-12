import { organizerLogin, organizerLogout, readJson, respond } from "@/lib/sos/server";

export function POST(req: Request) {
  return respond(async () => organizerLogin(req, (await readJson(req)).password));
}

export function DELETE(req: Request) {
  return respond(() => organizerLogout(req));
}
