// Gate every /api/* request to the single authorized user.
//
// In production the whole site sits behind Cloudflare Access, which injects:
//   - `Cf-Access-Authenticated-User-Email` for human browser sessions, and
//   - `Cf-Access-Jwt-Assertion` (with `common_name` = Client ID, no `email`)
//     for non-interactive Service Token clients (such as Cineprompt TV on
//     NVIDIA Shield Pro).
//
// Because a Cloudflare Pages origin is only reachable through Cloudflare's edge
// (there is no separate origin to hit directly), those edge-injected headers
// are trustworthy here. For extra defense-in-depth, set `CF_ACCESS_SERVICE_TOKEN_IDS`
// (comma-separated Client IDs) and/or `CF_ACCESS_AUD` in Pages Variables/Secrets.
// `wrangler pages dev` runs locally with no Access edge, so we allow requests
// only when LOCAL_DEV=1 (set in .dev.vars, which is git-ignored).
const ALLOWED_EMAIL = "daltino1@gmail.com";
const ACCESS_ISSUER_RE = /^https:\/\/[a-z0-9-]+\.cloudflareaccess\.com$/i;

interface AccessJwtPayload {
  email?: string;
  common_name?: string;
  iss?: string;
  aud?: string | string[];
  exp?: number;
}

function decodeJwtPayload(jwt: string): AccessJwtPayload | null {
  const parts = jwt.split(".");
  if (parts.length !== 3 || !parts[1]) return null;
  try {
    const b64 = parts[1].replace(/-/g, "+").replace(/_/g, "/");
    const padded = b64 + "=".repeat((4 - (b64.length % 4)) % 4);
    const json = atob(padded);
    const parsed = JSON.parse(json);
    return parsed && typeof parsed === "object" ? (parsed as AccessJwtPayload) : null;
  } catch {
    return null;
  }
}

function allowedServiceTokenIds(env: any): Set<string> | null {
  const raw = typeof env?.CF_ACCESS_SERVICE_TOKEN_IDS === "string" ? env.CF_ACCESS_SERVICE_TOKEN_IDS.trim() : "";
  if (!raw) return null;
  const ids = raw
    .split(/[\s,]+/)
    .map((s: string) => s.trim().toLowerCase())
    .filter(Boolean);
  return ids.length ? new Set(ids) : null;
}

function audMatches(payload: AccessJwtPayload, expectedAud: string): boolean {
  if (!expectedAud) return true;
  if (typeof payload.aud === "string") return payload.aud === expectedAud;
  if (Array.isArray(payload.aud)) return payload.aud.includes(expectedAud);
  return false;
}

export const onRequest = async (context: any) => {
  const { request, env, next } = context;

  if (env.LOCAL_DEV === "1") {
    context.data = { email: "local-dev", authMode: "local-dev" };
    return next();
  }

  const email = request.headers.get("Cf-Access-Authenticated-User-Email");
  if (email && email.toLowerCase() === ALLOWED_EMAIL) {
    context.data = { email, authMode: "email" };
    return next();
  }

  // Service Token path (Android TV / automated clients): Cloudflare Access
  // validates CF-Access-Client-Id + CF-Access-Client-Secret at the edge and
  // injects Cf-Access-Jwt-Assertion with `common_name` = the token's Client ID.
  const assertion = request.headers.get("Cf-Access-Jwt-Assertion");
  if (assertion) {
    const payload = decodeJwtPayload(assertion);
    const commonName = typeof payload?.common_name === "string" ? payload.common_name.trim() : "";
    const iss = typeof payload?.iss === "string" ? payload.iss.trim() : "";
    const notExpired = typeof payload?.exp !== "number" || payload.exp * 1000 > Date.now() - 60_000;
    const expectedAud = typeof env?.CF_ACCESS_AUD === "string" ? env.CF_ACCESS_AUD.trim() : "";
    const clientIdHeader = (request.headers.get("CF-Access-Client-Id") || "").trim();
    const headerMatches = !clientIdHeader || clientIdHeader.toLowerCase() === commonName.toLowerCase();
    const pinned = allowedServiceTokenIds(env);
    const idAllowed = pinned
      ? pinned.has(commonName.toLowerCase())
      : commonName.toLowerCase().endsWith(".access");

    if (
      payload &&
      commonName &&
      ACCESS_ISSUER_RE.test(iss) &&
      notExpired &&
      audMatches(payload, expectedAud) &&
      headerMatches &&
      idAllowed
    ) {
      context.data = {
        email: ALLOWED_EMAIL,
        authMode: "service-token",
        serviceTokenId: commonName,
      };
      return next();
    }
  }

  return new Response(JSON.stringify({ error: "unauthorized" }), {
    status: 403,
    headers: { "content-type": "application/json" },
  });
};
