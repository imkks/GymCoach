package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.data.CoachBackendConfig
import com.evertrail.gymcoach.llm.BackendChatClient
import com.evertrail.gymcoach.llm.BackendChatError
import com.evertrail.gymcoach.llm.BackendChatResult
import com.evertrail.gymcoach.llm.ChatMessage
import com.evertrail.gymcoach.llm.ChatRole
import com.evertrail.gymcoach.llm.CoachBackendUrlResult
import com.evertrail.gymcoach.llm.CoachValidator
import com.evertrail.gymcoach.llm.validateCoachBackendUrl
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymTokens
import kotlinx.coroutines.launch

private data class ChatUiMessage(
    val role: ChatRole,
    val text: String,
    /** Numeric claims in this reply that weren't in anything we sent. */
    val unverifiedClaims: List<String> = emptyList()
)

/**
 * Coach chatbot against the user's own LLM backend (per-app key,
 * server-side persona). Honest states throughout: unconfigured shows
 * setup + deterministic offline data, unreachable shows the offline
 * summary, and a reply is only ever shown if the backend sent it.
 *
 * @param config null while the stored config is still loading.
 * @param contextMessage labelled factual data message sent once per
 * session (null = nothing real to send).
 * @param offlineSummary deterministic on-device summary for the
 * unconfigured/unreachable states.
 */
@Composable
fun CoachChatScreen(
    config: CoachBackendConfig?,
    onSaveConfig: (baseUrl: String, apiKey: String) -> Unit,
    resolveUserId: suspend () -> String,
    contextMessage: String?,
    offlineSummary: String,
    onOpenFormCheck: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val client = remember { BackendChatClient() }
    val messages = remember { mutableStateListOf<ChatUiMessage>() }
    var input by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<BackendChatError?>(null) }
    var lastFailedText by remember { mutableStateOf<String?>(null) }
    var sessionId by remember { mutableStateOf<String?>(null) }
    var userId by remember { mutableStateOf<String?>(null) }
    // Everything ever sent this session; numeric-claim caution checks
    // replies against it.
    val sentContext = remember { StringBuilder() }
    var settingsExpanded by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) { userId = resolveUserId() }
    LaunchedEffect(messages.size, sending) {
        val target = messages.size + if (sending) 1 else 0
        if (target > 0) listState.animateScrollToItem(target - 1)
    }

    fun send(text: String, appendUserBubble: Boolean, afterSessionLoss: Boolean = false) {
        val cfg = config ?: return
        if (sending || text.isBlank()) return
        if (appendUserBubble) {
            messages.add(ChatUiMessage(ChatRole.USER, text))
        }
        sending = true
        error = null
        scope.launch {
            // With a live session the server holds history + persona:
            // send only the new message. Without one, send the labelled
            // data message + visible history (which already ends with
            // this user message, appended above or on the first try).
            val outgoing: List<ChatMessage> = if (sessionId != null) {
                listOf(ChatMessage(ChatRole.USER, text))
            } else {
                buildList {
                    contextMessage?.let { add(ChatMessage(ChatRole.USER, it)) }
                    messages.forEach { add(ChatMessage(it.role, it.text)) }
                }
            }
            when (val result = client.chat(cfg, outgoing, sessionId, userId)) {
                is BackendChatResult.Success -> {
                    sessionId = result.reply.sessionId ?: sessionId
                    outgoing.forEach { sentContext.append(it.content).append('\n') }
                    val claims = CoachValidator.unverifiedNumericClaims(
                        result.reply.reply, sentContext.toString()
                    )
                    messages.add(
                        ChatUiMessage(ChatRole.ASSISTANT, result.reply.reply, claims)
                    )
                    lastFailedText = null
                    sending = false
                }
                is BackendChatResult.Failure -> {
                    val err = result.error
                    // Server forgot the session (restart/expiry): drop
                    // it and resend once with full visible history.
                    if (err is BackendChatError.Server &&
                        err.code == "session_not_found" &&
                        sessionId != null && !afterSessionLoss
                    ) {
                        sessionId = null
                        sending = false
                        send(text, appendUserBubble = false, afterSessionLoss = true)
                        return@launch
                    }
                    error = err
                    lastFailedText = text
                    sending = false
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .statusBarsPadding()
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = GymTokens.Spacing.ScreenPadding)
            .padding(top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GymIconCircleButton(
                icon = GymIcons.ArrowBack,
                contentDescription = "Back to Coach",
                onClick = onBack,
                size = 48.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Coach chat",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = GymColors.OnSurface
                )
                Text(
                    text = when {
                        config == null -> "Loading…"
                        config.isConfigured -> "Connected to your backend"
                        else -> "Not set up yet"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
            }
            TextButton(
                onClick = { settingsExpanded = !settingsExpanded },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (settingsExpanded) "Hide setup" else "Backend setup")
            }
        }

        if (config == null) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = GymColors.Primary)
            }
            return@Column
        }

        if (settingsExpanded || !config.isConfigured) {
            BackendSetupCard(
                config = config,
                contextMessage = contextMessage,
                onSaveConfig = { url, key ->
                    onSaveConfig(url, key)
                    // New backend/key = new server-side session.
                    sessionId = null
                    error = null
                    settingsExpanded = false
                }
            )
        }

        if (!config.isConfigured) {
            OfflineCoachCard(offlineSummary, onOpenFormCheck)
            Spacer(Modifier.weight(1f))
            return@Column
        }

        if (messages.isEmpty() && !sending) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Ask about training, form, or your last set. " +
                        "Replies come from your configured backend; the " +
                        "only app data sent is the summary in Backend setup.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "What should I fix first?",
                        "Plan my next session"
                    ).forEach { suggestion ->
                        GymPillChip(
                            label = suggestion,
                            selected = false,
                            onClick = { send(suggestion, appendUserBubble = true) }
                        )
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            items(messages) { msg -> ChatBubble(msg) }
            if (sending) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = GymColors.Primary,
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = "Coach is thinking…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                }
            }
        }

        error?.let { err ->
            ChatErrorBanner(
                error = err,
                onRetry = lastFailedText?.let { text ->
                    { send(text, appendUserBubble = false) }
                },
                onOpenSetup = { settingsExpanded = true }
            )
            if (err is BackendChatError.Unreachable) {
                OfflineCoachCard(offlineSummary, onOpenFormCheck)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("Message your coach") },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                maxLines = 4,
                enabled = !sending
            )
            GymPrimaryButton(
                text = "Send",
                onClick = {
                    val text = input.trim()
                    if (text.isNotEmpty()) {
                        input = ""
                        send(text, appendUserBubble = true)
                    }
                },
                enabled = !sending && input.isNotBlank()
            )
        }
    }
}

@Composable
private fun ChatBubble(msg: ChatUiMessage) {
    val isUser = msg.role == ChatRole.USER
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 16.dp, topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            color = if (isUser) GymColors.PrimaryContainer
            else GymColors.SurfaceContainer,
            modifier = Modifier.fillMaxWidth(0.88f)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = msg.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isUser) GymColors.OnPrimaryContainer
                    else GymColors.OnSurface
                )
                if (msg.unverifiedClaims.isNotEmpty()) {
                    Text(
                        text = "Unverified numbers: " +
                            msg.unverifiedClaims.joinToString(", ") +
                            " — not from your logged/measured data. " +
                            "Treat as general guidance, not a measurement.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.Warning
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatErrorBanner(
    error: BackendChatError,
    onRetry: (() -> Unit)?,
    onOpenSetup: () -> Unit
) {
    val (title, text, showRetry, showSetup) = when (error) {
        BackendChatError.NotConfigured -> BannerSpec(
            "Not set up", "Add your backend URL and API key to chat.",
            showRetry = false, showSetup = true
        )
        is BackendChatError.InvalidUrl -> BannerSpec(
            "Invalid backend URL", error.reason,
            showRetry = false, showSetup = true
        )
        is BackendChatError.Unreachable -> BannerSpec(
            "Backend unreachable", error.detail +
                " Your message was not answered — nothing below is an AI reply.",
            showRetry = true, showSetup = false
        )
        BackendChatError.Auth -> BannerSpec(
            "Key rejected",
            "The backend refused the API key (missing, wrong, or revoked). " +
                "Check Backend setup.",
            showRetry = false, showSetup = true
        )
        BackendChatError.RateLimited -> BannerSpec(
            "Rate limited",
            "Too many requests right now. Wait a minute and retry.",
            showRetry = true, showSetup = false
        )
        BackendChatError.BudgetExceeded -> BannerSpec(
            "Monthly budget reached",
            "This app's token budget on the backend is exhausted. " +
                "Raise it on the server or wait for next month.",
            showRetry = false, showSetup = false
        )
        is BackendChatError.Server -> BannerSpec(
            "Backend error", error.message,
            showRetry = true, showSetup = false
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StatusBanner(
            text = text,
            tone = BannerTone.ERROR,
            title = title,
            icon = GymIcons.Warning
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (showRetry && onRetry != null) {
                TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Retry")
                }
            }
            if (showSetup) {
                TextButton(onClick = onOpenSetup, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Open backend setup")
                }
            }
        }
    }
}

private data class BannerSpec(
    val title: String,
    val text: String,
    val showRetry: Boolean,
    val showSetup: Boolean
)

/** Deterministic on-device data, clearly labelled — never an LLM reply. */
@Composable
private fun OfflineCoachCard(offlineSummary: String, onOpenFormCheck: () -> Unit) {
    GymCard {
        Text(
            text = "OFFLINE — FROM YOUR DEVICE",
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold
            ),
            color = GymColors.OnSurfaceVariant
        )
        Text(
            text = offlineSummary,
            style = MaterialTheme.typography.bodyMedium,
            color = GymColors.OnSurface
        )
        TextButton(
            onClick = onOpenFormCheck,
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Text("Open form check")
        }
    }
}

@Composable
private fun BackendSetupCard(
    config: CoachBackendConfig,
    contextMessage: String?,
    onSaveConfig: (String, String) -> Unit
) {
    var urlField by remember(config.baseUrl) { mutableStateOf(config.baseUrl) }
    var keyField by remember(config.apiKey) { mutableStateOf(config.apiKey) }
    var keyVisible by remember { mutableStateOf(false) }
    var contextShown by remember { mutableStateOf(false) }

    val urlResult = if (urlField.isBlank()) null else validateCoachBackendUrl(urlField)
    val bothBlank = urlField.isBlank() && keyField.isBlank()
    val canSave = bothBlank ||
        (urlResult is CoachBackendUrlResult.Valid && keyField.isNotBlank())

    GymCard {
        Text(
            text = "Backend setup",
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.SemiBold
            ),
            color = GymColors.OnSurface
        )
        Text(
            text = "Point GymCoach at your LLM backend and paste its " +
                "per-app API key. The key is stored only on this device — " +
                "never in backups or exports — and no key ships in the app.",
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant
        )
        OutlinedTextField(
            value = urlField,
            onValueChange = { urlField = it },
            label = { Text("Backend base URL") },
            placeholder = { Text("https://chat.example.com") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            isError = urlResult is CoachBackendUrlResult.Invalid,
            supportingText = {
                when (urlResult) {
                    is CoachBackendUrlResult.Invalid -> Text(urlResult.reason)
                    is CoachBackendUrlResult.Valid -> if (urlResult.cleartextDev) {
                        Text(
                            "Development only: http:// sends your API key " +
                                "and messages unencrypted on this network."
                        )
                    }
                    null -> {}
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = keyField,
            onValueChange = { keyField = it },
            label = { Text("App API key") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            visualTransformation = if (keyVisible) VisualTransformation.None
            else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(onClick = { keyVisible = !keyVisible }) {
                    Text(if (keyVisible) "Hide" else "Show")
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GymPrimaryButton(
                text = if (bothBlank && config.isConfigured) "Remove saved backend"
                else "Save",
                onClick = { onSaveConfig(urlField.trim(), keyField.trim()) },
                enabled = canSave
            )
            if (contextMessage != null) {
                TextButton(
                    onClick = { contextShown = !contextShown },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (contextShown) "Hide sent context" else "What context is sent?")
                }
            }
        }
        if (contextShown && contextMessage != null) {
            Text(
                text = contextMessage,
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
        }
        Text(
            text = "Video and raw measurements never leave your phone. " +
                "Chat messages go to the backend above, which stores the " +
                "conversation server-side.",
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant
        )
    }
}
