import { redirect } from "next/navigation";

// Demo: the dashboard is open to everyone, no sign-in.
export default function OrganizerAccess() {
  redirect("/dashboard");
}
