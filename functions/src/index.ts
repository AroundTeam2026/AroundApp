// Co-authored-by: OpenAI Codex <noreply@openai.com>
// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>

import { initializeApp } from "firebase-admin/app";

initializeApp();

// Every deployed function is exported from here, one line each.
export { notifyVenueReservation } from "./venueReservation";
export { notifyVenueCancellation } from "./venueCancellation";
export { notifyVenueProof } from "./venueProof";
export { notifyReservationAnswered } from "./reservationAnswered";
export { notifyProofAnswered } from "./proofAnswered";
export { notifyChatMessage } from "./chatMessage";
export { notifyChatClosing } from "./chatClosing";
export { notifyReservationChatMessage } from "./reservationChat";
export { updateReservationChatSummary } from "./reservationChatSummary";
export { closeReservationChat } from "./reservationChatClosing";
export { cleanUpEndedPresences } from "./presenceCleanup";
