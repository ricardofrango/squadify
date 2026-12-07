package com.sportssoftw.squadcall.coach.presentation.billing

import androidx.compose.runtime.Composable

// The browser has no Play Billing: plans are asked for, as on iOS (TECHNICAL_DECISIONS, the coach web app).
@Composable
actual fun rememberStoreBilling(): StoreBilling = NoStoreBilling
