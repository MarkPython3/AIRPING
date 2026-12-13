import type { SosIncident } from "@/lib/sos/types";

export const actionLabels = {
  ACKNOWLEDGE: "Acknowledge",
  IN_PROGRESS: "Send help",
  RESOLVED: "Mark resolved",
  CANCELLED: "Accept cancellation",
  DECLINE_CANCEL: "Decline cancellation",
} as const;

export type SosAction = keyof typeof actionLabels;

export const isMesh = (sos: SosIncident) => sos.id.startsWith("mesh-");

/** The one thing to do next. Mesh alerts (from the phones) have two steps, and the phone hears about each. */
export function primaryAction(sos: SosIncident): SosAction | null {
  if (sos.status === "BACKEND_RECEIVED") return isMesh(sos) ? "IN_PROGRESS" : "ACKNOWLEDGE";
  if (sos.status === "OPERATOR_ACKNOWLEDGED") return "IN_PROGRESS";
  if (sos.status === "IN_PROGRESS") return "RESOLVED";
  return null;
}

/** Less common choices, only on the local server path (alerts uploaded by a gateway phone). */
export function secondaryActions(sos: SosIncident): SosAction[] {
  if (isMesh(sos)) return [];
  const more: SosAction[] = [];
  if (sos.status === "OPERATOR_ACKNOWLEDGED") more.push("RESOLVED");
  if (sos.cancellationRequested && sos.status !== "CANCELLED" && sos.status !== "RESOLVED") more.push("CANCELLED", "DECLINE_CANCEL");
  return more;
}
