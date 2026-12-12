import Pitch from "@/components/pitch/Pitch";
import { androidDownloadUrl } from "@/lib/download";

export const metadata = {
  title: "AIRPING — The crowd becomes the network",
  description: "No signal. Still connected. Discover AIRPING’s offline festival network, Android messaging and organizer console.",
};

export default function Home() {
  return <Pitch downloadUrl={androidDownloadUrl()} />;
}
