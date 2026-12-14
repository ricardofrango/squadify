package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.exception.ForbiddenException
import com.sportssoftw.squadcall.exception.PlanLimitException
import com.sportssoftw.squadcall.model.Section
import com.sportssoftw.squadcall.model.SectionIssue
import kotlinx.coroutines.CancellationException
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("com.sportssoftw.squadcall.domain.usecase.OverviewSections")

/**
 * One part of an overview (TECHNICAL_DECISIONS §94), read through the use case behind its own route, so it keeps that
 * route's access check and plan rule. What the caller can't have doesn't fail the whole screen: it comes back with no
 * value and why ([SectionIssue]): a plan that doesn't have it, a role that may not see it, or a failed read.
 */
internal suspend fun <T> overviewSection(name: String, read: suspend () -> T): Section<T> = try {
    Section(value = read())
} catch (e: CancellationException) {
    throw e
} catch (e: PlanLimitException) {
    Section(issue = SectionIssue.NOT_IN_PLAN)
} catch (e: ForbiddenException) {
    Section(issue = SectionIssue.HIDDEN)
} catch (e: Exception) {
    logger.warn("The overview's {} couldn't be read", name, e)
    Section(issue = SectionIssue.FAILED)
}
