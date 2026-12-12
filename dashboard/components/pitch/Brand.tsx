export default function Brand({ large = false }: { large?: boolean }) {
  return <span className={`pitch-brand ${large ? "pitch-brand-large" : ""}`}><svg viewBox="28 28 52 52" fill="none" aria-hidden="true"><path d="M37,47 C46.4,37.6 61.6,37.6 71,47 M44,55 C49.5,49.5 58.5,49.5 64,55" stroke="currentColor" strokeWidth="3.2" strokeLinecap="round"/><circle cx="54" cy="65" r="3.5" fill="var(--signal)"/></svg><span>AirPing<span className="pitch-brand-dot">.</span></span></span>;
}
