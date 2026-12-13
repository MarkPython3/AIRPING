import { clamp, ease } from "../Crowd";
import PhoneFrame from "./PhoneFrame";

const DRAFT = "Meet at the sound tower?";

function Bubble({ mine, text, meta, delivered, joinsAbove, joinsBelow, style }: {
  mine: boolean; text: string; meta?: string; delivered?: boolean;
  joinsAbove?: boolean; joinsBelow?: boolean; style?: React.CSSProperties;
}) {
  const cls = ["ph-bubble", mine ? "is-mine" : "is-theirs", joinsAbove ? "joins-above" : "", joinsBelow ? "joins-below" : ""].join(" ");
  return (
    <div className={cls} style={style}>
      <p>{text}</p>
      {meta && <span className="ph-meta">{delivered && <i />}{meta}</span>}
    </div>
  );
}

/**
 * The chat thread from ChatScreens.kt, as a pure function of scroll progress (0..1), so
 * scrubbing backwards un-sends the message. Mara types and sends at .30; the packet reaches
 * Ioana at .65; the delivery receipt is back at .83.
 */
export default function ChatScreen({ side, local }: { side: "sender" | "receiver"; local: number }) {
  const typed = Math.round(clamp((local - .06) / .22) * DRAFT.length);
  const sent = local >= .30;
  const draft = side === "sender" && !sent ? DRAFT.slice(0, typed) : "";
  const arrive = side === "sender" ? ease((local - .30) / .06) : ease((local - .65) / .06);
  const delivered = local >= .83;
  const peer = side === "sender" ? "Ioana" : "Mara";

  return (
    <PhoneFrame className="ph-chat">
      <div className="ph-thread-head">
        <svg className="ph-chevron" viewBox="0 0 22 22"><path d="M13.6 4.4 7 11l6.6 6.6" /></svg>
        <span className="ph-monogram">{peer[0]}</span>
        <span className="ph-thread-name">
          <b>{peer}</b>
          <small>Out of range · via mesh</small>
        </span>
      </div>
      <div className="ph-conversation">
        {side === "sender" ? (
          <>
            <Bubble mine={false} text="That set was unreal" joinsBelow />
            <Bubble mine={false} text="Where are you? Can’t find you anywhere" joinsAbove meta="22:41" />
            <Bubble mine text="Left of the main stage" joinsBelow />
            <Bubble mine text="Phone says no service lol" joinsAbove meta="22:42  ·  Delivered" delivered />
            {arrive > 0 && (
              <Bubble mine text={DRAFT} meta={`22:45  ·  ${delivered ? "Delivered" : "Sending"}`} delivered={delivered}
                style={{ opacity: arrive, transform: `translateY(${(1 - arrive) * 14}px) scale(${.94 + arrive * .06})` }} />
            )}
          </>
        ) : (
          <>
            <Bubble mine text="That set was unreal" joinsBelow />
            <Bubble mine text="Where are you? Can’t find you anywhere" joinsAbove meta="22:41  ·  Delivered" delivered />
            <Bubble mine={false} text="Left of the main stage" joinsBelow />
            <Bubble mine={false} text="Phone says no service lol" joinsAbove meta="22:42" />
            {arrive > 0 && (
              <Bubble mine={false} text={DRAFT} meta="22:45"
                style={{ opacity: arrive, transform: `translateY(${(1 - arrive) * 14}px) scale(${.94 + arrive * .06})` }} />
            )}
          </>
        )}
      </div>
      <div className="ph-composer">
        <small>Not in range. Messages wait and leave when a path opens.</small>
        <div className="ph-composer-row">
          <span className={`ph-input ${draft ? "has-text" : ""}`}>
            {draft || "Message"}
            {side === "sender" && !sent && local > .04 && <i className="ph-caret" />}
          </span>
          <span className={`ph-send ${draft ? "is-ready" : ""}`}>
            <svg viewBox="0 0 20 20"><path d="M10 15.6V4.8M10 4.4 4.8 9.6M10 4.4l5.2 5.2" /></svg>
          </span>
        </div>
      </div>
    </PhoneFrame>
  );
}
