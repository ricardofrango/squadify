package com.sportssoftw.squadcall.data.service

import com.google.auth.oauth2.GoogleCredentials
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.AndroidConfig
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.MessagingErrorCode
import com.google.firebase.messaging.MulticastMessage
import com.sportssoftw.squadcall.domain.service.GoalPush
import com.sportssoftw.squadcall.domain.service.PushNotificationService
import com.sportssoftw.squadcall.model.MatchScore
import com.sportssoftw.squadcall.model.PushLink
import com.sportssoftw.squadcall.model.PushMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.io.ByteArrayInputStream

/**
 * Sends via the Firebase Admin SDK, for both servers (TECHNICAL_DECISIONS §72), each with its own
 * Firebase project's service account ([serviceAccountJson]): the clubs server's `squadcall-958d3`, the
 * coach server's the coach's own Firebase project. [FirebaseApp] is process-wide singleton state, so initialization
 * is guarded by [FirebaseApp.getApps] rather than relying solely on this class's own single-instance
 * Koin registration.
 *
 * Sends no literal message text at all -- only a [PushMessage]: a string resource *key* and its
 * ordered arguments, which the client resolves against its own device-locale resources, the same
 * mechanism the rest of the app already uses for EN/PT -- see TECHNICAL_DECISIONS.md §27. It goes as
 * FCM data only, never a notification payload: the app always draws the notification itself, which is
 * what lets a match's pushes be one chat-style notification per match (§56).
 */
/**
 * [teamLogoUrl] gives the public address of our side's picture for a push's link (or null), shown as the
 * notification's image: the club's logo on the clubs server, the age group's crest on the coach server;
 * [opponentLogoUrl] a match's opponent's, for a match's notification. Blank [serviceAccountJson]:
 * nothing is sent, only logged. [onDeadTokens] is given the tokens Firebase says no longer work, so the
 * caller can delete them (TECHNICAL_DECISIONS §96); a failure there never fails the send.
 */
class FirebaseAdminPushNotificationService(
    private val serviceAccountJson: String,
    private val teamLogoUrl: suspend (link: PushLink) -> String? = { null },
    private val opponentLogoUrl: suspend (matchId: String) -> String? = { null },
    private val onDeadTokens: suspend (tokens: List<String>) -> Unit = {}
) : PushNotificationService {
    private val logger = LoggerFactory.getLogger(javaClass)

    init {
        if (FirebaseApp.getApps().isEmpty() && serviceAccountJson.isNotBlank()) {
            try {
                val credentials = GoogleCredentials.fromStream(
                    ByteArrayInputStream(serviceAccountJson.toByteArray())
                )
                FirebaseApp.initializeApp(FirebaseOptions.builder().setCredentials(credentials).build())
            } catch (e: Exception) {
                logger.error("Failed to initialize FirebaseApp -- push notifications will be skipped", e)
            }
        }
    }

    override suspend fun sendClubMembershipAdded(tokens: List<String>, link: PushLink, clubName: String) {
        send(tokens, PushMessage(link, INVITES_CHANNEL, "push_club_membership_added", listOf(clubName)))
    }

    override suspend fun sendAgeGroupStaffAdded(tokens: List<String>, link: PushLink, ageGroupName: String, clubName: String) {
        send(tokens, PushMessage(link, AGE_GROUP_CHANNEL, "push_age_group_staff_added", listOf(ageGroupName, clubName)))
    }

    override suspend fun sendMatchScheduled(tokens: List<String>, link: PushLink, teamName: String, opponentName: String) {
        send(tokens, matchMessage(link, AGE_GROUP_CHANNEL, "push_match_scheduled", listOf(teamName, opponentName), teamName, opponentName))
    }

    override suspend fun sendMatchRescheduled(tokens: List<String>, link: PushLink, teamName: String, opponentName: String) {
        send(tokens, matchMessage(link, AGE_GROUP_CHANNEL, "push_match_rescheduled", listOf(teamName, opponentName), teamName, opponentName))
    }

    override suspend fun sendMatchCancelled(tokens: List<String>, link: PushLink, teamName: String, opponentName: String) {
        send(tokens, matchMessage(link, AGE_GROUP_CHANNEL, "push_match_cancelled", listOf(teamName, opponentName), teamName, opponentName))
    }

    override suspend fun sendMatchKickedOff(tokens: List<String>, link: PushLink, teamName: String, opponentName: String) {
        send(tokens, matchMessage(link, LIVE_MATCHES_CHANNEL, "push_match_kicked_off", listOf(teamName, opponentName), teamName, opponentName))
    }

    override suspend fun sendHalfTime(tokens: List<String>, link: PushLink, teamName: String, opponentName: String, score: MatchScore) {
        send(tokens, matchMessage(link, LIVE_MATCHES_CHANNEL, "push_half_time", scoreArgs(teamName, opponentName, score), teamName, opponentName))
    }

    override suspend fun sendSecondHalfStarted(tokens: List<String>, link: PushLink, teamName: String, opponentName: String) {
        send(tokens, matchMessage(link, LIVE_MATCHES_CHANNEL, "push_second_half_started", listOf(teamName, opponentName), teamName, opponentName))
    }

    override suspend fun sendMatchFinished(tokens: List<String>, link: PushLink, teamName: String, opponentName: String, score: MatchScore) {
        send(tokens, matchMessage(link, LIVE_MATCHES_CHANNEL, "push_match_finished", scoreArgs(teamName, opponentName, score), teamName, opponentName))
    }

    override suspend fun sendGoalScored(tokens: List<String>, link: PushLink, teamName: String, opponentName: String, score: MatchScore, goal: GoalPush) {
        send(tokens, goalMessage(link, teamName, opponentName, score, goal))
    }

    override suspend fun sendTeamCreated(tokens: List<String>, link: PushLink, teamNames: List<String>, ageGroupName: String, clubName: String) {
        if (teamNames.size == 1) {
            send(tokens, PushMessage(link, AGE_GROUP_CHANNEL, "push_team_created_one", listOf(teamNames.first(), ageGroupName)))
        } else {
            send(tokens, PushMessage(link, AGE_GROUP_CHANNEL, "push_team_created_many", listOf(teamNames.joinToString(", "), ageGroupName)))
        }
    }

    override suspend fun sendCallUpReady(tokens: List<String>, link: PushLink, teamName: String, opponentName: String, players: Int) {
        send(tokens, matchMessage(link, AGE_GROUP_CHANNEL, "push_call_up_ready", listOf(players.toString(), teamName, opponentName), teamName, opponentName))
    }

    override suspend fun sendStaffJoined(tokens: List<String>, link: PushLink, name: String, ageGroupName: String) {
        send(tokens, PushMessage(link, AGE_GROUP_CHANNEL, "push_staff_joined", listOf(name, ageGroupName)))
    }

    private suspend fun send(tokens: List<String>, message: PushMessage) {
        if (tokens.isEmpty()) return
        if (serviceAccountJson.isBlank() || FirebaseApp.getApps().isEmpty()) {
            logger.warn("FIREBASE_SERVICE_ACCOUNT_JSON not set -- skipping push to {} device(s) ({})", tokens.size, message.bodyKey)
            return
        }
        // Our team's lines and every other push carry the club's logo (§57); a scorer or opponent line
        // carries its own picture, or none (the app then shows their initial). Best effort: without it
        // the push still goes, just without the picture.
        val needsClubLogo = message.imageUrl == null && (message.thread?.sender ?: PushMessage.Sender.TEAM) == PushMessage.Sender.TEAM
        val clubLogo = try {
            if (needsClubLogo || message.thread != null) teamLogoUrl(message.link) else null
        } catch (e: Exception) {
            logger.warn("Couldn't look up our side's picture for a push ({})", message.link, e)
            null
        }
        // A match's notification shows our club in front of the opponent (the app draws them as one).
        val opponentLogo = message.link.matchId?.takeIf { message.thread != null }?.let { matchId ->
            try {
                opponentLogoUrl(matchId)
            } catch (e: Exception) {
                logger.warn("Couldn't look up match {}'s opponent logo for a push", matchId, e)
                null
            }
        }
        val withImage = message.copy(
            imageUrl = if (needsClubLogo) clubLogo else message.imageUrl,
            thread = message.thread?.copy(teamImageUrl = clubLogo, opponentImageUrl = opponentLogo)
        )
        try {
            // A single MulticastMessage tops out at 500 tokens -- club-wide live-match pushes are the
            // one caller here that can plausibly exceed that, so this chunks rather than assuming the
            // association-push callers' small lists forever stay the only ones.
            tokens.chunked(500).forEach { chunk ->
                val multicast = MulticastMessage.builder()
                    .addAllTokens(chunk)
                    // Data only, no notification payload: the app always draws it (so a match's pushes
                    // can be one notification), and high priority so it's delivered at once, even
                    // while the phone dozes.
                    .putAllData(withImage.toData())
                    .setAndroidConfig(AndroidConfig.builder().setPriority(AndroidConfig.Priority.HIGH).build())
                    .build()
                // The Admin SDK's send calls block on real HTTP I/O -- hop off whatever dispatcher the
                // calling use case is on rather than tying up a request coroutine.
                val response = withContext(Dispatchers.IO) {
                    FirebaseMessaging.getInstance().sendEachForMulticast(multicast)
                }
                if (response.failureCount > 0) {
                    logger.error("Push send of {} had {} failure(s)", message.bodyKey, response.failureCount)
                    val dead = deadTokens(chunk, response.responses.map { it.exception?.messagingErrorCode })
                    if (dead.isNotEmpty()) {
                        try {
                            onDeadTokens(dead)
                            logger.info("Removed {} dead push token(s)", dead.size)
                        } catch (e: Exception) {
                            logger.warn("Couldn't remove {} dead push token(s)", dead.size, e)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            logger.error("Push send threw", e)
        }
    }

    companion object {
        // Mirror SquadcallMessagingService's NOTIFICATION_CHANNEL_* constants on the Android client --
        // see TECHNICAL_DECISIONS.md's push-notifications section.
        const val INVITES_CHANNEL = "invites"
        const val AGE_GROUP_CHANNEL = "age_group"
        const val LIVE_MATCHES_CHANNEL = "live_matches"

        /**
         * The tokens of [tokens] that will never work again, from Firebase's per-token answers
         * ([errorCodes], same order; null = delivered or a failure with no code). UNREGISTERED always
         * (uninstalled app or rotated token). INVALID_ARGUMENT only when some other token of the same
         * send went through: then it is this token that is malformed, not the message -- a bad
         * message would fail every token and must not wipe them all.
         */
        fun deadTokens(tokens: List<String>, errorCodes: List<MessagingErrorCode?>): List<String> {
            val anyDelivered = errorCodes.any { it == null }
            return tokens.zip(errorCodes).mapNotNull { (token, code) ->
                token.takeIf {
                    code == MessagingErrorCode.UNREGISTERED || (code == MessagingErrorCode.INVALID_ARGUMENT && anyDelivered)
                }
            }
        }

        // FCM data values are strings -- every Android string resource these name must use %N$s for every
        // placeholder, including the score numbers, or getString(id, *args) throws a format mismatch.
        fun scoreArgs(teamName: String, opponentName: String, score: MatchScore) =
            listOf(teamName, score.ourScore.toString(), score.opponentScore.toString(), opponentName)

        /** A line in the match's notification from our team ("Sub-13 A vs Fontelas"). */
        fun matchMessage(link: PushLink, channelId: String, bodyKey: String, args: List<String>, teamName: String, opponentName: String) =
            PushMessage(link, channelId, bodyKey, args, thread = PushMessage.MatchThread(teamName, opponentName, PushMessage.Sender.TEAM, teamName))

        /**
         * "Goal! Sub-13 A 2 - 1 Fontelas", from whoever's goal it was: our scorer (with their photo), the
         * opponent (with their logo), or our team when nobody's credited (an own goal, the score box).
         */
        fun goalMessage(link: PushLink, teamName: String, opponentName: String, score: MatchScore, goal: GoalPush): PushMessage {
            // A local: GoalPush lives in :server:core, so its property can't be smart cast here.
            val scorerName = goal.scorerName
            val (sender, senderName) = when {
                !goal.forUs -> PushMessage.Sender.OPPONENT to opponentName
                scorerName != null -> PushMessage.Sender.SCORER to scorerName
                else -> PushMessage.Sender.TEAM to teamName
            }
            return PushMessage(
                link, LIVE_MATCHES_CHANNEL, "push_goal_scored", scoreArgs(teamName, opponentName, score),
                imageUrl = goal.imageUrl,
                thread = PushMessage.MatchThread(teamName, opponentName, sender, senderName)
            )
        }
    }
}
