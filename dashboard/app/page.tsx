// 👤 PERSOANA 3 — aici va veni HERO PAGE-ul (mai târziu).
// Deocamdată trimite direct la dashboard.
import { redirect } from "next/navigation";

export default function Home() {
  redirect("/dashboard");
}
