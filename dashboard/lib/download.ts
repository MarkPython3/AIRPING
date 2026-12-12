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
