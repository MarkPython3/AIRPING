export type SosCategory = "UNSPECIFIED" | "MEDICAL" | "SECURITY" | "OTHER";
export type SosStatus = "BACKEND_RECEIVED" | "OPERATOR_ACKNOWLEDGED" | "IN_PROGRESS" | "RESOLVED" | "CANCELLED";

// Populate only when the positioning integration supplies an authorized observation.
export interface SosLocation {
  latitude: number;
  longitude: number;
  accuracyMeters: number;
  observedAt: number;
  festivalZone?: string;
}

export interface SosIncident {
  version: 1;
  id: string;
  participantId: string;
  displayName: string;
  category: SosCategory;
  createdAt: number;
  expiresAt: number;
  battery?: number;
  receivedAt: number;
  acknowledgedAt: number | null;
  resolvedAt: number | null;
  cancellationRequested: boolean;
  cancellationRevision: number;
  status: SosStatus;
  revision: number;
  location: SosLocation | null;
  /** Dashboard only: when the person stopped their alert from the phone. */
  stoppedAt?: number;
}

export interface SosDashboardSnapshot {
  incidents: SosIncident[];
  counts: { active: number; pending: number; resolved: number };
}

export const categoryLabels: Record<SosCategory, string> = {
  UNSPECIFIED: "Unspecified", MEDICAL: "Medical", SECURITY: "Security", OTHER: "Other",
};

export const statusLabels: Record<SosStatus, string> = {
  BACKEND_RECEIVED: "Waiting for acknowledgement",
  OPERATOR_ACKNOWLEDGED: "Acknowledged",
  IN_PROGRESS: "Help on the way",
  RESOLVED: "Resolved",
  CANCELLED: "Cancelled",
};

export const isActive = (incident: SosIncident) =>
  incident.status !== "CANCELLED" && incident.status !== "RESOLVED";

/** The four steps the phone shows in its SOS screen, word for word (app/…/ui/SosScreen.kt). */
export const PHONE_STEPS = ["Sent", "Organizers have it", "Help on the way", "Resolved"] as const;

export interface ProgressStep {
  label: string;
  /** When the step was reached, if it was. */
  at: number | null;
  done: boolean;
  /** The step the alert is waiting on next. */
  next: boolean;
}

export interface Progress {
  /** Index of the last step reached: 0 sent … 3 resolved. */
  step: number;
  /** Stopped by the person (mesh) or cancelled (server path) before it was resolved. */
  stopped: boolean;
  steps: ProgressStep[];
}

/** One mapping from an alert's status to the phone's four steps, shared by the card, banner and feed. */
export function progressOf(incident: SosIncident): Progress {
  const step =
    incident.status === "RESOLVED" ? 3 :
    incident.status === "IN_PROGRESS" ? 2 :
    incident.status === "CANCELLED" && incident.acknowledgedAt !== null ? 2 :
    1; // it reached the organizers: that is how it got here
  const stopped = incident.status === "CANCELLED";
  const times = [incident.createdAt, incident.receivedAt, incident.acknowledgedAt, incident.resolvedAt];
  return {
    step,
    stopped,
    steps: PHONE_STEPS.map((label, index) => ({
      label,
      at: index <= step ? times[index] ?? null : null,
      done: index <= step,
      next: !stopped && index === step + 1,
    })),
  };
}

/** Short state for lists and the banner: what the organizers need to know at a glance. */
export function stageOf(incident: SosIncident): { label: string; tone: "danger" | "signal" | "mute" } {
  switch (incident.status) {
    case "BACKEND_RECEIVED": return { label: "Needs help", tone: "danger" };
    case "OPERATOR_ACKNOWLEDGED": return { label: "Acknowledged", tone: "danger" };
    case "IN_PROGRESS": return { label: "Help on the way", tone: "signal" };
    case "RESOLVED": return { label: "Resolved", tone: "mute" };
    case "CANCELLED": return { label: incident.id.startsWith("mesh-") ? "Stopped by sender" : "Cancelled", tone: "mute" };
  }
}

/** Seconds from the organizers getting the alert to sending help, once they have. */
export const responseSeconds = (incident: SosIncident) =>
  incident.acknowledgedAt === null ? null : Math.max(0, Math.round((incident.acknowledgedAt - incident.receivedAt) / 1000));

/** 75 → "1:15", 3725 → "1:02:05". */
export function formatElapsed(seconds: number): string {
  const s = Math.max(0, Math.floor(seconds));
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const rest = String(s % 60).padStart(2, "0");
  return h ? `${h}:${String(m).padStart(2, "0")}:${rest}` : `${m}:${rest}`;
}
