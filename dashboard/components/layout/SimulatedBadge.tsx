// The one label that says the crowd is simulated (the SOS alerts are real).
export default function SimulatedBadge() {
  return (
    <span
      className="inline-flex shrink-0 items-center gap-1.5 whitespace-nowrap rounded-full border border-dashed border-mute/70 px-2 py-0.5 text-[11px] font-semibold text-ink"
      title="Crowd, heatmap, festival time and SOS positions are simulated. SOS alerts themselves are real."
      data-testid="simulated-badge"
    >
      <span className="h-1.5 w-1.5 rounded-full border border-ink" aria-hidden />
      Simulated crowd
    </span>
  );
}
