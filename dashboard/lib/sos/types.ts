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
