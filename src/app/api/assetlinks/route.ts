export const dynamic = "force-dynamic";

/**
 * Digital Asset Links برای اپ اندروید (Trusted Web Activity).
 * این فایل از آدرس /.well-known/assetlinks.json سرو می‌شود (rewrite در next.config.ts).
 *
 * مقادیر را از خروجی PWABuilder یا Bubblewrap بردارید و در متغیرهای محیطی سرور تنظیم کنید:
 *   ANDROID_PACKAGE_NAME=app.gooya.tts
 *   ANDROID_SHA256_FINGERPRINTS=AA:BB:CC:...   (چند اثر انگشت را با ویرگول جدا کنید)
 *
 * بدون این مقادیر اپ همچنان کار می‌کند، اما بالای آن نوار آدرس مرورگر دیده می‌شود.
 */
export async function GET() {
  const packageName = process.env.ANDROID_PACKAGE_NAME?.trim();
  const fingerprints = (process.env.ANDROID_SHA256_FINGERPRINTS ?? "")
    .split(",")
    .map((s) => s.trim().toUpperCase())
    .filter(Boolean);

  const body =
    packageName && fingerprints.length
      ? [
          {
            relation: ["delegate_permission/common.handle_all_urls"],
            target: {
              namespace: "android_app",
              package_name: packageName,
              sha256_cert_fingerprints: fingerprints,
            },
          },
        ]
      : [];

  return Response.json(body, {
    headers: { "Content-Type": "application/json", "Cache-Control": "public, max-age=300" },
  });
}
