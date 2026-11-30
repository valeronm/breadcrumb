// Writers whose fixes' times were spread or restamped rather than observed.
const IMPLIES_MOTION = new Set(["manual", "google_timeline"]);

/** The app's TrackOrigin.impliesMotion: a code this viewer doesn't know, or none, reads as measured. */
export const impliesMotion = (source) => IMPLIES_MOTION.has(source);
