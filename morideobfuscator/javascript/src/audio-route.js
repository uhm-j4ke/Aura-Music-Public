/*
 * Based on ArchiveTune Mori resolveWithClients, see THIRD_PARTY.md.
 * © Rukamori — github.com/rukamori — GPL-3.0
 */

export const ANONYMOUS_CLIENT = "MWEB";
export const ALTERNATE_ANONYMOUS_CLIENT = "VISIONOS";
export const AUTHENTICATED_CLIENT = "WEB_CREATOR";

export async function resolveAudioRoute(authenticated, resolve) {
  if (authenticated) return resolve(AUTHENTICATED_CLIENT);
  try {
    return await resolve(ANONYMOUS_CLIENT);
  } catch (error) {
    if (error?.noDirectAudio !== true) throw error;
    return resolve(ALTERNATE_ANONYMOUS_CLIENT);
  }
}
