package com.sportssoftw.squadcall.coach.presentation.billing

import androidx.compose.runtime.Composable

// The App Store's subscriptions come in their own change (REQUIREMENTS, payments); until then iOS asks for plans.
@Composable
actual fun rememberStoreBilling(): StoreBilling = NoStoreBilling
