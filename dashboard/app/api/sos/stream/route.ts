import { ApiError, dashboardSnapshot, requireOrganizer, respond } from "@/lib/sos/server";

let openStreams = 0;

export function GET(req: Request) {
  return respond(() => {
    requireOrganizer(req);
    if (openStreams >= 32) throw new ApiError(429, "SOS stream limit reached");
    openStreams++;
    const encoder = new TextEncoder();
    let interval: ReturnType<typeof setInterval> | undefined;
    let closed = false;
    function cleanup() {
      if (closed) return;
      closed = true;
      openStreams--;
      clearInterval(interval);
      req.signal.removeEventListener("abort", cleanup);
    }
    const stream = new ReadableStream<Uint8Array>({
      start(controller) {
        let latest = "";
        let heartbeat = 0;
        function send() {
          if (closed || (controller.desiredSize ?? 0) <= 0) return;
          try {
            requireOrganizer(req);
            const current = JSON.stringify(dashboardSnapshot());
            if (current !== latest) {
              latest = current;
              controller.enqueue(encoder.encode("data: " + current + "\n\n"));
              heartbeat = 0;
            } else if (++heartbeat >= 15) {
              controller.enqueue(encoder.encode(": keepalive\n\n"));
              heartbeat = 0;
            }
          } catch {
            cleanup();
            controller.close();
          }
        }
        req.signal.addEventListener("abort", cleanup, { once: true });
        if (req.signal.aborted) {
          cleanup();
          controller.close();
          return;
        }
        send();
        if (!closed) interval = setInterval(send, 1000);
      },
      cancel: cleanup,
    });
    return new Response(stream, { headers: {
      "Content-Type": "text/event-stream; charset=utf-8",
      "Cache-Control": "no-store, no-transform",
      "X-Accel-Buffering": "no",
    } });
  });
}
