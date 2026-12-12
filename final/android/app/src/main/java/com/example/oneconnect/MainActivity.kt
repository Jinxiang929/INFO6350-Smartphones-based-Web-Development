package com.example.oneconnect

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.oneconnect.ui.BookingScreen
import com.example.oneconnect.ui.NearbyStoresScreen
import com.example.oneconnect.ui.MyAppointmentsScreen
import com.example.oneconnect.viewmodel.MyAppointmentsViewModel
import com.example.oneconnect.viewmodel.NearbyStoresViewModel
import com.example.oneconnect.viewmodel.BookingViewModel
import com.stripe.android.PaymentConfiguration
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheetResult
import com.example.oneconnect.ui.HomeScreen
import com.example.oneconnect.ui.OneConnectTab
import com.example.oneconnect.ui.LoginScreen
import com.example.oneconnect.ui.theme.OneConnectTheme
import com.example.oneconnect.viewmodel.HealthUiState
import com.example.oneconnect.viewmodel.HealthViewModel
import com.example.oneconnect.viewmodel.LoginUiState
import com.example.oneconnect.viewmodel.LoginViewModel
import com.example.oneconnect.ui.MfaScreen

import androidx.compose.runtime.rememberCoroutineScope
import com.example.oneconnect.ui.requestGoogleIdToken
import kotlinx.coroutines.launch
import com.example.oneconnect.ui.ChatScreen
import com.example.oneconnect.viewmodel.ChatViewModel

import androidx.lifecycle.compose.LifecycleStartEffect
import com.example.oneconnect.ui.SmsGatewayScreen
import com.example.oneconnect.viewmodel.SmsGatewayViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val healthViewModel = ViewModelProvider(this)[HealthViewModel::class.java]
        val loginViewModel = ViewModelProvider(this)[LoginViewModel::class.java]
        val chatViewModel = ViewModelProvider(this)[ChatViewModel::class.java]
        val smsViewModel = ViewModelProvider(this)[SmsGatewayViewModel::class.java]
        val bookingViewModel = ViewModelProvider(this)[BookingViewModel::class.java]
        val nearbyViewModel = ViewModelProvider(this)[NearbyStoresViewModel::class.java]
        val appointmentsViewModel = ViewModelProvider(this)[MyAppointmentsViewModel::class.java]

        val publishableKey = getString(R.string.stripe_publishable_key).trim()
        val paymentConfigured = publishableKey.startsWith("pk_test_") &&
                publishableKey != "pk_test_REPLACE_ME"
        if (paymentConfigured) {
            PaymentConfiguration.init(applicationContext, publishableKey)
        }
        val paymentSheet = PaymentSheet.Builder paymentResult@{ result ->
            val signedIn = loginViewModel.uiState.value as? LoginUiState.SignedIn
                ?: return@paymentResult
            if (appointmentsViewModel.uiState.value.checkout?.sheetPresented == true) {
                when (result) {
                    is PaymentSheetResult.Completed -> {
                        appointmentsViewModel.completePayment(signedIn.accessToken)
                    }
                    is PaymentSheetResult.Canceled -> appointmentsViewModel.cancelPayment()
                    is PaymentSheetResult.Failed -> appointmentsViewModel.reportPaymentError(
                        "The payment form could not complete. Check your connection and try again."
                    )
                }
            } else {
                when (result) {
                    is PaymentSheetResult.Completed -> {
                        bookingViewModel.refreshPayment(signedIn.accessToken)
                    }
                    is PaymentSheetResult.Canceled -> Unit
                    is PaymentSheetResult.Failed -> bookingViewModel.reportPaymentSheetFailure(
                        "The payment form could not complete. Check your connection and try again."
                    )
                }
            }
        }.build(this)

        setContent {
            OneConnectTheme {
                val scope = rememberCoroutineScope()
                val healthState by healthViewModel.uiState.collectAsStateWithLifecycle()
                val loginState by loginViewModel.uiState.collectAsStateWithLifecycle()

                when (val state = loginState) {
                    is LoginUiState.SignedIn -> {
                        val chatState by chatViewModel.uiState.collectAsStateWithLifecycle()
                        val smsState by smsViewModel.uiState.collectAsStateWithLifecycle()
                        val bookingState by bookingViewModel.uiState.collectAsStateWithLifecycle()
                        val nearbyState by nearbyViewModel.uiState.collectAsStateWithLifecycle()
                        val appointmentsState by appointmentsViewModel.uiState.collectAsStateWithLifecycle()
                        var selectedTab by rememberSaveable(state.email) {
                            mutableStateOf(OneConnectTab.Explore)
                        }
                        val signInAgain: () -> Unit = {
                            bookingViewModel.resetSession()
                            nearbyViewModel.close()
                            appointmentsViewModel.close()
                            chatViewModel.reset()
                            smsViewModel.reset()
                            loginViewModel.signOut {
                                CredentialManager.create(applicationContext)
                                    .clearCredentialState(ClearCredentialStateRequest())
                            }
                        }

                        val openAppointments: () -> Unit = {
                            if (!bookingState.busy && !appointmentsState.actionBusy) {
                                bookingViewModel.close()
                                appointmentsViewModel.open(state.accessToken)
                                selectedTab = OneConnectTab.Explore
                            }
                        }

                        HomeScreen(
                            health = healthState,
                            selectedTab = selectedTab,
                            onSelectTab = { selectedTab = it },
                            navigationEnabled = !bookingState.busy && !appointmentsState.actionBusy,
                            onRetry = healthViewModel::checkHealth,
                            onLogOut = signInAgain
                        ) {
                            BackHandler(
                                enabled = selectedTab == OneConnectTab.Explore &&
                                        (bookingState.isOpen || appointmentsState.isOpen),
                                onBack = {
                                    if (appointmentsState.isOpen) {
                                        if (!appointmentsState.actionBusy) appointmentsViewModel.close()
                                    } else {
                                        bookingViewModel.close()
                                    }
                                }
                            )
                            when (selectedTab) {
                                OneConnectTab.Explore -> {
                                    if (appointmentsState.isOpen) {
                                        LaunchedEffect(appointmentsState.checkout?.clientSecret) {
                                            val secret = appointmentsState.checkout?.clientSecret
                                                ?: return@LaunchedEffect
                                            appointmentsViewModel.paymentSheetPresented()
                                            paymentSheet.presentWithPaymentIntent(
                                                paymentIntentClientSecret = secret,
                                                configuration = PaymentSheet.Configuration(
                                                    merchantDisplayName = "OneConnect"
                                                )
                                            )
                                        }
                                        MyAppointmentsScreen(
                                            state = appointmentsState,
                                            onBack = appointmentsViewModel::close,
                                            onRefresh = { appointmentsViewModel.refresh(state.accessToken) },
                                            onOpenQr = { appointment ->
                                                appointmentsViewModel.openQr(state.accessToken, appointment)
                                            },
                                            onPay = { appointment ->
                                                if (paymentConfigured) {
                                                    appointmentsViewModel.pay(state.accessToken, appointment)
                                                } else {
                                                    appointmentsViewModel.reportPaymentError(
                                                        "Set the Stripe Sandbox publishable key in stripe_config.xml."
                                                    )
                                                }
                                            },
                                            onCancel = { bookingId ->
                                                appointmentsViewModel.cancelAppointment(state.accessToken, bookingId)
                                            },
                                            onRefreshQr = { appointmentsViewModel.refreshQr(state.accessToken) },
                                            onCloseQr = appointmentsViewModel::closeQr,
                                            onSignInAgain = signInAgain
                                        )
                                    } else if (bookingState.isOpen) {
                                        LaunchedEffect(bookingState.paymentClientSecret) {
                                            val secret = bookingState.paymentClientSecret ?: return@LaunchedEffect
                                            bookingViewModel.consumePaymentClientSecret()
                                            paymentSheet.presentWithPaymentIntent(
                                                paymentIntentClientSecret = secret,
                                                configuration = PaymentSheet.Configuration(
                                                    merchantDisplayName = "OneConnect"
                                                )
                                            )
                                        }
                                        bookingState.receipt?.let { receipt ->
                                            LifecycleStartEffect(receipt.bookingId) {
                                                bookingViewModel.refreshPayment(state.accessToken)
                                                onStopOrDispose { }
                                            }
                                        }
                                        BookingScreen(
                                            state = bookingState,
                                            onBack = bookingViewModel::close,
                                            onReload = { bookingViewModel.reload(state.accessToken) },
                                            onService = bookingViewModel::selectService,
                                            onDate = bookingViewModel::selectDate,
                                            onTime = bookingViewModel::selectTime,
                                            onBook = { bookingViewModel.submit(state.accessToken) },
                                            onPay = {
                                                if (paymentConfigured) {
                                                    bookingViewModel.pay(state.accessToken)
                                                } else {
                                                    bookingViewModel.reportPaymentSheetFailure(
                                                        "Set the Stripe Sandbox publishable key in stripe_config.xml."
                                                    )
                                                }
                                            },
                                            onRefreshPayment = { bookingViewModel.refreshPayment(state.accessToken) },
                                            onSignInAgain = signInAgain
                                        )
                                    } else {
                                        LaunchedEffect(state.accessToken) {
                                            nearbyViewModel.loadDirectory(state.accessToken)
                                        }
                                        NearbyStoresScreen(
                                            state = nearbyState,
                                            onStart = { context ->
                                                nearbyViewModel.start(context, state.accessToken)
                                            },
                                            onStop = nearbyViewModel::stop,
                                            onSelectStore = { store ->
                                                bookingViewModel.open(store.id, state.accessToken)
                                            },
                                            onRetryDirectory = {
                                                nearbyViewModel.loadDirectory(state.accessToken)
                                            },
                                            onOpenAppointments = openAppointments,
                                            onSignInAgain = signInAgain
                                        )
                                    }
                                }

                                OneConnectTab.Messages -> {
                                    LifecycleStartEffect(state.accessToken) {
                                        smsViewModel.startWatching(state.accessToken)
                                        onStopOrDispose { smsViewModel.stopWatching() }
                                    }
                                    SmsGatewayScreen(
                                        state = smsState,
                                        onBack = { selectedTab = OneConnectTab.Explore },
                                        onSelectLine = smsViewModel::selectLine,
                                        onDraftChange = smsViewModel::updateDraft,
                                        onSend = { smsViewModel.send(state.accessToken) },
                                        onSignInAgain = signInAgain
                                    )
                                }

                                OneConnectTab.Help -> {
                                    LifecycleStartEffect(state.accessToken) {
                                        chatViewModel.setChatOpen(true)
                                        onStopOrDispose { chatViewModel.setChatOpen(false) }
                                    }
                                    ChatScreen(
                                        state = chatState,
                                        onBack = { selectedTab = OneConnectTab.Explore },
                                        onDraftChange = chatViewModel::updateDraft,
                                        onSend = { chatViewModel.sendMessage(state.accessToken) },
                                        onBookAppointment = { storeId ->
                                            if (!bookingState.busy && !appointmentsState.actionBusy) {
                                                appointmentsViewModel.close()
                                                bookingViewModel.open(storeId, state.accessToken)
                                                selectedTab = OneConnectTab.Explore
                                            }
                                        },
                                        onViewAppointments = openAppointments,
                                        onMyLanguageChange = chatViewModel::setMyLanguage,
                                        onAutoTranslateChange = chatViewModel::setAutoTranslate,
                                        onPreviewTranslation = { language ->
                                            chatViewModel.previewTranslation(language, state.accessToken)
                                        },
                                        onPreviewTextChange = chatViewModel::updatePreviewText,
                                        onCancelPreview = chatViewModel::cancelPreview,
                                        onConfirmPreview = {
                                            chatViewModel.confirmTranslation(state.accessToken)
                                        },
                                        onTranslateIncoming = { index ->
                                            chatViewModel.translateIncoming(index, state.accessToken)
                                        },
                                        onToggleRecording = {
                                            chatViewModel.toggleRecording(state.accessToken)
                                        },
                                        onCancelRecording = chatViewModel::cancelRecording,
                                        onMicrophonePermissionDenied =
                                            chatViewModel::reportMicrophonePermissionDenied,
                                        onToggleReplyPlayback = { index ->
                                            chatViewModel.toggleReplyPlayback(index, state.accessToken)
                                        },
                                        onStopPlayback = chatViewModel::stopPlayback,
                                        onSignInAgain = signInAgain
                                    )
                                }
                            }
                        }
                    }
                    LoginUiState.SigningOut -> Box(
                        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Signing out...")
                    }
                    is LoginUiState.AwaitingCode -> MfaScreen(
                        state = state,
                        isConnected = healthState is HealthUiState.Success,
                        onVerify = loginViewModel::verifyCode,
                        onResend = loginViewModel::resendCode,
                        onBackToSignIn = loginViewModel::backToSignIn
                    )
                    else -> LoginScreen(
                        state = state,
                        isConnected = healthState is HealthUiState.Success,
                        onSignIn = loginViewModel::signIn,
                        onGoogleSignIn = {
                            scope.launch {
                                loginViewModel.signInWithGoogle { clientId, nonce ->
                                    requestGoogleIdToken(this@MainActivity, clientId, nonce)
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}
