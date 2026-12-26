package com.chuatzeyee.dusk

import android.content.Context
import androidx.compose.runtime.Composable
import com.chuatzeyee.dusk.kit.HomeLine
import kotlinx.coroutines.flow.Flow

// The one place the launcher touches the Sessions (Deckie) and Home Assistant modules.

@Composable
fun SessionsHost(onClose: () -> Unit) = com.chuatzeyee.dusk.deck.SessionsScreen(onClose)

@Composable
fun HouseHost(onClose: () -> Unit) = com.chuatzeyee.dusk.ha.HomeAssistantScreen(onClose)

fun sessionsLine(context: Context): Flow<HomeLine?> = com.chuatzeyee.dusk.deck.DeckHome.line(context)

/** True when the intent is a tap on a session alert, which should land on the Sessions screen. */
fun opensSessions(intent: android.content.Intent?): Boolean = intent != null && com.chuatzeyee.dusk.deck.DeckHome.opens(intent)
fun houseLine(context: Context): Flow<HomeLine?> = com.chuatzeyee.dusk.ha.HaHome.line(context)

/** The user's pinned Home Assistant tiles as one row for the home screen; draws nothing until there is something to show. */
@Composable
fun HousePins(max: Int, modifier: androidx.compose.ui.Modifier, onOpen: () -> Unit) = com.chuatzeyee.dusk.ha.HomeAssistantPins(max, modifier, onOpen)
