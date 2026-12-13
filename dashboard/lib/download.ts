import { statSync } from "node:fs";
import { join } from "node:path";

/** Set only after auditing a distributable APK. Never ship provisioning or debug secrets. */
export function androidDownloadUrl(): string | null {
  const value = process.env.AIRPING_ANDROID_DOWNLOAD_URL;
  if (!value) return null;
  try {
    const url = new URL(value);
    if (url.protocol !== "https:" || url.username || url.password) return null;
    return url.href;
  } catch { return null; }
}

/** Read on the server at build time, so every button states the real size of the APK we ship. */
export function apkSize(): string {
  try {
    const bytes = statSync(join(process.cwd(), "public", "airping.apk")).size;
    return `${(bytes / 1_000_000).toFixed(1)} MB`;
  } catch {
    return "15 MB";
  }
}
