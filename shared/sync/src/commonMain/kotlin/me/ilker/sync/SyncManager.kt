package me.ilker.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import me.ilker.balance_tracker.sdk.BalanceTrackerSDK
import me.ilker.balance_tracker.sync.LinkedDevice
import me.ilker.balance_tracker.sync.SyncImportResult
import me.ilker.balance_tracker.sync.SyncSnapshot
import me.ilker.core.Manager
import me.ilker.sync.platform.deviceDisplayName
import me.ilker.sync.platform.deviceModel
import me.ilker.sync.platform.hasNearbyDevicePermissions
import me.ilker.sync.protocol.DescriptorCodec
import me.ilker.sync.protocol.DeviceDescriptor
import me.ilker.sync.protocol.DeviceType
import me.ilker.sync.protocol.FramedLink
import me.ilker.sync.protocol.IncomingSyncRequest
import me.ilker.sync.protocol.PairingMessage
import me.ilker.sync.protocol.PairingMessageCodec
import me.ilker.sync.protocol.PairingPayload
import me.ilker.sync.protocol.PairingResult
import me.ilker.sync.protocol.SyncMessage
import me.ilker.sync.protocol.SyncMessageCodec
import me.ilker.sync.protocol.SyncPayloadCodec
import me.ilker.sync.protocol.SyncProtocolException
import me.ilker.sync.protocol.SyncSessionResult
import me.ilker.sync.protocol.deviceFingerprint
import me.ilker.sync.protocol.randomNonce
import me.ilker.sync.protocol.readMessageText
import me.ilker.sync.protocol.runPairingSession
import me.ilker.sync.protocol.runSyncSession
import me.ilker.sync.protocol.unpairProof
import me.ilker.sync.protocol.verifiesUnpair
import me.ilker.sync.transport.DiscoveredDevice
import me.ilker.sync.transport.SyncDiscoveryException
import me.ilker.sync.transport.SyncLink
import me.ilker.sync.transport.SyncTransport
import me.ilker.sync.transport.SyncTransportException
import me.ilker.sync.transport.SyncUnavailableReason
import me.ilker.sync.transport.createSyncLink
import me.ilker.sync.transport.isLiveSyncSupported
import kotlin.time.Clock

class SyncManager(
    private val sdk: BalanceTrackerSDK
) : Manager<SyncState, SyncIntent, SyncSideEffect>() {
    private val currentState = MutableStateFlow(SyncState(liveSyncSupported = isLiveSyncSupported()))

    /**
     * Whether the sync screen is currently on screen.
     *
     * The manager outlives the navigation entry so a transfer can continue while the user visits
     * another screen. Visibility is tracked separately from that lifetime: an idle link still stops
     * on the way out, while an active session is allowed to finish.
     */
    private val screenVisible = MutableStateFlow(false)

    /**
     * Whether the home screen is the visible surface.
     *
     * Automatic sync is not limited to the sync screen: keeping the home screen open is enough for
     * two paired devices to catch up. The two flags are kept separate because leaving one surface
     * for the other should not tear the link down in between.
     */
    private val homeVisible = MutableStateFlow(false)

    /**
     * Whether the Android foreground service is keeping sync alive in the background.
     *
     * Unlike the two visibility flags this does not mean a user is looking at the app. It is what
     * lets the auto-sync loop keep the radio and its link while the app is not in front, and it is
     * only set by the platform service that owns the persistent notification.
     */
    private val backgroundActive = MutableStateFlow(false)

    /** True while a surface the user can see is showing sync content. */
    private fun interactiveSurfaceVisible(): Boolean = screenVisible.value || homeVisible.value

    /**
     * True while automatic sync has an owner: either a visible screen or the background service.
     *
     * Every teardown path uses this rather than screen visibility alone, so backgrounding the app no
     * longer stops the link the service is counting on.
     */
    private fun autoSyncSurfaceVisible(): Boolean =
        interactiveSurfaceVisible() || backgroundActive.value

    /** The running scan, so it can be stopped when the user leaves the screen. */
    private var scanJob: Job? = null

    /**
     * The automatic paired-sync loop.
     *
     * Only the side chosen by [shouldInitiateAutoSync] scans and connects; the other keeps
     * advertising and accepts the session. The loop is surface-scoped: leaving both home and the
     * sync screen stops it unless a transfer is already running, in which case that transfer is
     * allowed to finish.
     */
    private var autoSyncJob: Job? = null

    /**
     * Set while a peer waits on screen, so the session can be released when the user answers.
     *
     * A deferred rather than a boolean: the answer is read exactly once, by the coroutine blocked on
     * it, and a flag would let a second tap answer a session that has already moved on.
     */
    private var pendingApproval: CompletableDeferred<Boolean>? = null

    /** The same mechanism for the numeric comparison shown while pairing over Bluetooth. */
    private var pendingPairingApproval: CompletableDeferred<Boolean>? = null

    private var link: SyncLink? = null

    /**
     * Serialises every scan, including the silent ones that validate or revoke a link.
     *
     * A platform link has one scanner, so overlapping windows would replace each other's callback and
     * leave one caller waiting forever for results that will never arrive.
     */
    private val scanMutex = Mutex()

    /**
     * Serialises link creation.
     *
     * Home and the background service can both try to open the link as the app starts or resumes.
     * Without this, both could see no link and register a GATT server and advertiser, leaving two
     * radios advertising under different addresses and letting the peer connect twice.
     */
    private val linkMutex = Mutex()

    /** Serialises the check-then-start sequence of the automatic loop for the same reason. */
    private val autoSyncStartMutex = Mutex()

    override val state: StateFlow<SyncState> = currentState.asStateFlow()
    override val sideEffect = Channel<SyncSideEffect>(capacity = Channel.BUFFERED)

    override fun sendIntent(intent: SyncIntent) {
        when (intent) {
            SyncIntent.Load -> load()
            SyncIntent.Refresh -> refresh()
            SyncIntent.BackgroundStarted -> backgroundStarted()
            SyncIntent.BackgroundStopped -> backgroundStopped()
            SyncIntent.ScreenLeft -> screenLeft()
            SyncIntent.HomeResumed -> homeResumed()
            SyncIntent.HomePaused -> homePaused()
            SyncIntent.Pair -> pair()
            is SyncIntent.PairWith -> pairWith(intent.code)
            is SyncIntent.PairDevice -> pairDevice(intent.deviceId)
            SyncIntent.AcceptPairing -> answerPairing(true)
            SyncIntent.RejectPairing -> answerPairing(false)
            SyncIntent.Discover -> discover()
            SyncIntent.StopDiscovering -> stopDiscovering()
            is SyncIntent.SelectDevice -> selectDevice(intent.deviceId)
            SyncIntent.SyncNow -> syncNow()
            SyncIntent.AcceptIncoming -> answer(true)
            SyncIntent.RejectIncoming -> answer(false)
            SyncIntent.Export -> export()
            is SyncIntent.Import -> import(intent.code)
            SyncIntent.Unpair -> unpair()
            SyncIntent.DismissPairingCode -> {
                // The code is only useful while it is on screen. The secret itself stays saved, so a
                // later sync can still use it; the sheet is just the way to hand it over.
                currentState.update { it.copy(pairingCode = null, isPairingInProgress = false) }
            }
            SyncIntent.DismissOutcome -> currentState.update { it.copy(outcome = null) }
        }
    }

    private fun load() {
        screenVisible.value = true
        scope.launch {
            val paired = sdk.getPairingSecret() != null
            currentState.update {
                it.copy(
                    isLoading = false,
                    deviceId = sdk.deviceId(),
                    alias = sdk.deviceAlias().ifBlank { deviceDisplayName() },
                    paired = paired,
                    linkedDevice = sdk.getLinkedDevice(),
                    lastSyncedAt = sdk.lastSyncedAt(),
                    liveSyncSupported = isLiveSyncSupported()
                )
            }

            // A transfer that started before the user left is still using the link. Reopening or
            // validating it here would race the session, so only an idle screen sets one up.
            if (!screenVisible.value || currentState.value.isSyncing || currentState.value.isPairing) {
                return@launch
            }

            // Start advertising as soon as the screen opens, so the other phone can find this one
            // without the user doing anything here. Paired devices advertise too: that is what lets
            // the peer reach them to sync, and to report that it has just unpaired. Only when the
            // permissions are already held: a prompt before the user asked for anything would be a
            // worse first impression than waiting for the "look for nearby devices" tap.
            if (isLiveSyncSupported() && hasNearbyDevicePermissions()) {
                if (ensureLink() && paired) {
                    // Marked before the revocation scan so an incoming session that arrives while
                    // that short scan runs is accepted without showing a prompt.
                    currentState.update { it.copy(isAutoSyncActive = true) }
                    reconcileLinkedPeerOnce()
                    if (currentState.value.paired) startAutoSyncIfPossible()
                }
            }
        }
    }

    /**
     * Re-reads the pairing without claiming a visible surface.
     *
     * The background service starts at process launch for an install that is already paired, before
     * any screen exists. It needs the linked peer and the last-sync time as much as the UI does.
     */
    private fun refresh() {
        scope.launch {
            currentState.update {
                it.copy(
                    isLoading = false,
                    deviceId = it.deviceId.ifBlank { sdk.deviceId() },
                    alias = it.alias.ifBlank { sdk.deviceAlias().ifBlank { deviceDisplayName() } },
                    paired = sdk.getPairingSecret() != null,
                    linkedDevice = sdk.getLinkedDevice(),
                    lastSyncedAt = sdk.lastSyncedAt(),
                    liveSyncSupported = isLiveSyncSupported()
                )
            }
        }
    }

    /**
     * Starts the background half of automatic sync.
     *
     * The foreground service calls this as soon as it is created, including after Android restarts
     * the process. The link is opened here rather than by a screen, and the caller keeps it alive by
     * leaving [backgroundActive] set until the service is destroyed.
     */
    private fun backgroundStarted() {
        backgroundActive.value = true
        scope.launch {
            currentState.update {
                it.copy(
                    isLoading = false,
                    deviceId = it.deviceId.ifBlank { sdk.deviceId() },
                    alias = it.alias.ifBlank { sdk.deviceAlias().ifBlank { deviceDisplayName() } },
                    paired = sdk.getPairingSecret() != null,
                    linkedDevice = sdk.getLinkedDevice(),
                    lastSyncedAt = sdk.lastSyncedAt(),
                    liveSyncSupported = isLiveSyncSupported()
                )
            }

            if (!currentState.value.paired ||
                !currentState.value.liveSyncSupported ||
                !hasNearbyDevicePermissions() ||
                !backgroundActive.value
            ) {
                return@launch
            }

            if (ensureAutoSyncLink() == null || !backgroundActive.value) return@launch
            currentState.update { it.copy(isAutoSyncActive = true) }
            startAutoSyncIfPossible()
        }
    }

    /** Releases what the service owned, unless a visible surface or a transfer still needs it. */
    private fun backgroundStopped() {
        backgroundActive.value = false
        stopAutoSyncIfHidden()
        stopLinkIfScreenLeft()
    }

    /**
     * Starts automatic sync when the home screen is resumed.
     *
     * The sync screen loads the pairing state itself; home only refreshes what it needs, and does
     * nothing at all while nothing is paired. Permissions are never requested here: without them
     * the app stays quiet rather than interrupting the user with a prompt they did not ask for.
     */
    private fun homeResumed() {
        homeVisible.value = true
        if (screenVisible.value) return

        scope.launch {
            val paired = sdk.getPairingSecret() != null
            currentState.update {
                it.copy(
                    isLoading = false,
                    deviceId = it.deviceId.ifBlank { sdk.deviceId() },
                    alias = it.alias.ifBlank { sdk.deviceAlias().ifBlank { deviceDisplayName() } },
                    paired = paired,
                    linkedDevice = sdk.getLinkedDevice(),
                    lastSyncedAt = sdk.lastSyncedAt(),
                    liveSyncSupported = isLiveSyncSupported()
                )
            }

            if (!paired ||
                !currentState.value.liveSyncSupported ||
                !hasNearbyDevicePermissions() ||
                !homeVisible.value
            ) {
                return@launch
            }

            if (ensureAutoSyncLink() == null || !homeVisible.value) return@launch
            currentState.update { it.copy(isAutoSyncActive = true) }
            startAutoSyncIfPossible()
        }
    }

    /** Stops automatic sync when home leaves the foreground, unless the sync screen still needs it. */
    private fun homePaused() {
        homeVisible.value = false
        stopAutoSyncIfHidden()
        stopLinkIfScreenLeft()
    }

    /**
     * Handles the navigation entry going away.
     *
     * A running transfer keeps the radio: that is what lets the user visit another screen without
     * interrupting it. Everything else is torn down here, and prompts are declined because nobody is
     * left to answer them. Session paths keep the link until their own completion notices that the
     * screen is gone.
     */
    private fun screenLeft() {
        screenVisible.value = false
        stopAutoSyncIfHidden()

        // Also covers a session that has connected but has not raised its prompt yet: without a
        // screen nobody can answer it, and leaving the deferred waiting would hold the peer open.
        val waitingForUser =
            currentState.value.pairingPrompt != null ||
                currentState.value.incomingRequest != null ||
                pendingPairingApproval != null ||
                pendingApproval != null
        if (waitingForUser) {
            pendingPairingApproval?.complete(false)
            pendingApproval?.complete(false)
            pendingPairingApproval = null
            pendingApproval = null
            currentState.update {
                it.copy(
                    pairingPrompt = null,
                    incomingRequest = null,
                    isIncomingRequestAnswered = true
                )
            }
        }

        stopScanning()

        // The picker is screen-local: keeping stale rows would let the user start a session with
        // a device that may no longer be reachable when they return.
        currentState.update { it.copy(nearbyDevices = emptyList(), selectedDeviceId = null) }

        // A session that is still running keeps the link it is using, and home keeps automatic sync
        // running when the user goes back to it. Everything else can release the radio.
        if (!currentState.value.isSyncing &&
            !currentState.value.isPairing &&
            !autoSyncSurfaceVisible()
        ) {
            stopLink()
        }
    }

    /**
     * Mints a secret and shows it as text for a device that has no radio to pair over.
     *
     * Desktop and web builds use the same out-of-band secret as the document exchange, so this is the
     * only way they can join a pairing. Phones find each other over Bluetooth instead.
     */
    private fun pair() {
        scope.launch {
            val code = PairingPayload.create()
            sdk.savePairingSecret(PairingPayload.decode(code), linkedDevice = null)
            currentState.update {
                it.copy(
                    paired = false,
                    isPairingInProgress = true,
                    pairingCode = code
                )
            }
        }
    }

    /** Adopts a secret created on another device, pasted or typed from the code it showed. */
    private fun pairWith(code: String) {
        scope.launch {
            val secret = runCatching { PairingPayload.decode(code) }
                .getOrElse {
                    currentState.update {
                        it.copy(outcome = SyncOutcome.Failed(SyncFailure.UnreadableCode))
                    }
                    return@launch
                }

            sdk.savePairingSecret(secret, linkedDevice = null)
            currentState.update {
                it.copy(
                    paired = true,
                    isPairingInProgress = false,
                    pairingCode = null,
                    outcome = null
                )
            }
        }
    }

    /**
     * Connects to the device the user picked and pairs over Bluetooth.
     *
     * The connection carries the whole handshake, including the new secret, so nothing has to travel
     * through a camera or a copied code. Both users see the same six-character code and accept on
     * their own device before the secret is created.
     */
    private fun pairDevice(deviceId: String) {
        val state = currentState.value
        if (state.isPairing || state.pairingPrompt != null || state.isSyncing || state.paired) return
        val device = state.nearbyDevices.firstOrNull { it.id == deviceId } ?: return

        scope.launch {
            // Scanning while connecting slows the handshake on some stacks, and the user has already
            // picked the peer, so the window has served its purpose.
            stopScanning()
            currentState.update { it.copy(isPairing = true, outcome = null) }
            if (!ensureLink()) {
                currentState.update { it.copy(isPairing = false) }
                return@launch
            }
            val current = link ?: return@launch

            try {
                val transport = current.connectTo(device.id)
                val result = runPairingSession(
                    transport = transport,
                    local = PairingMessage.Hello(
                        device = localDescriptor(sdk.getPairingSecret()),
                        nonce = randomNonce()
                    ),
                    peerHello = null,
                    onPeer = ::askPairingApproval,
                    onPaired = ::rememberPairing
                )

                currentState.update { it.copy(isPairing = false) }
                when (result) {
                    is PairingResult.Paired -> {
                        // The stack has just torn down the pairing connection. Letting it settle for a
                        // moment keeps the immediate first sync from racing the disconnect on stacks
                        // that report the next connect before the old one is fully gone.
                        delay(PairingToSyncDelayMillis)
                        // Pairing exists to enable a sync, and the peer acknowledged storing the secret
                        // before this returned, so the first sync can follow immediately.
                        selectDevice(device.id)
                        syncNow()
                    }

                    PairingResult.Declined -> {
                        currentState.update {
                            it.copy(outcome = SyncOutcome.Declined)
                        }
                        stopLinkIfScreenLeft()
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                currentState.update { it.copy(isPairing = false, pairingPrompt = null) }
                fail(throwable)
            }
        }
    }

    /**
     * Opens the link and starts advertising, or reuses the one already running.
     *
     * Advertising and serving are shared by every attempt, while a session is one connection, so the
     * link outlives an individual scan window and is dropped when the screen is left or a session
     * that continued off-screen finishes.
     *
     * @return false when the link could not be opened, after reporting the failure as an outcome.
     */
    private suspend fun ensureLink(): Boolean = linkMutex.withLock {
        val wasOpen = link != null
        val current = try {
            startLink()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            fail(throwable)
            return@withLock false
        }
        if (!wasOpen) listenForIncomingSessions(current)
        true
    }

    /**
     * Starts advertising, serving and scanning together.
     *
     * All three run at once because a device has to be reachable while it waits: whoever taps first
     * connects out, and whoever was already on this screen receives.
     */
    private fun discover() {
        val state = currentState.value
        if (state.isDiscovering) return
        if (!state.liveSyncSupported) {
            currentState.update { it.copy(outcome = SyncOutcome.Failed(SyncFailure.BluetoothUnusable)) }
            return
        }

        scope.launch {
            if (!ensureLink()) return@launch
            val created = link ?: return@launch
            currentState.update { it.copy(isDiscovering = true, outcome = null) }

            scanWindow(created)
        }
    }

    private fun stopDiscovering() {
        stopLink()
    }

    /**
     * Drops the radio link and the picker rows that depended on it.
     *
     * Only safe when no session is using the link. The completion paths call this after a transfer
     * ends and the user has already left the screen.
     */
    private fun stopLink() {
        link?.stop()
        link = null
        stopScanning()
        currentState.update {
            it.copy(
                nearbyDevices = emptyList(),
                selectedDeviceId = null
            )
        }
    }

    /**
     * Turns the radio off after a session ends if no surface that owns automatic sync is visible.
     *
     * A session that is still running is left alone: this can be reached from pairing cleanup while
     * the first sync has already been queued.
     */
    private fun stopLinkIfScreenLeft() {
        if (autoSyncSurfaceVisible() || currentState.value.isSyncing) return
        stopLink()
    }

    /**
     * Ends the scan window without touching the link.
     *
     * The link keeps advertising and serving, because a chosen peer still has to connect back on the
     * session that follows; only the picker stops growing.
     */
    private fun stopScanning() {
        scanJob?.cancel()
        scanJob = null
        currentState.update { it.copy(isDiscovering = false) }
    }

    /**
     * Runs a full scan window, filling the picker as devices appear.
     *
     * Discovery does not stop early once something is found: the user chooses from the list, so
     * returning on the first hit would hide the device they actually meant.
     */
    private suspend fun scanWindow(current: SyncLink) {
        // Scoped to the window and closed when it ends. A channel owned by the manager instead would
        // outlive the scan, leaving this loop waiting on a picker nobody is filling.
        val found = Channel<DiscoveredDevice>(Channel.UNLIMITED)
        scanJob = scope.launch {
            try {
                scanMutex.withLock {
                    current.discover(timeoutMillis = ScanWindowMillis) { device -> found.send(device) }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                fail(throwable)
            } finally {
                found.close()
                scanJob = null
                currentState.update { it.copy(isDiscovering = false) }
            }
        }

        for (device in found) {
            // Seeing the peer advertise the unpaired placeholder means the secret was removed on the
            // other end: the stored link can never authenticate again, so drop it here as well.
            val linked = currentState.value.linkedDevice
            if (currentState.value.paired && linked != null && device.descriptor.revokesLink(linked)) {
                forgetPairing()
            }

            // BLE addresses rotate, so the same phone can arrive again under a new address. Identity
            // comes from the advertisement instead of the address, and the newest sighting replaces
            // the old row so a later connection uses the address that is actually live.
            val nearby = device.toNearbyDevice()
            currentState.update { state ->
                val selected = state.nearbyDevices.firstOrNull { it.id == state.selectedDeviceId }
                state.copy(
                    nearbyDevices = state.nearbyDevices.withNearbyDevice(nearby),
                    selectedDeviceId = if (selected?.deviceId == nearby.deviceId) {
                        nearby.id
                    } else {
                        state.selectedDeviceId
                    }
                )
            }
        }
    }

    /**
     * A short, silent scan on entry that catches a peer which unpaired while this screen was closed.
     *
     * Nothing is reported when the peer is absent: a device that is simply not nearby has not revoked
     * anything, and clearing the link just because it stayed silent would be destructive.
     */
    private suspend fun reconcileLinkedPeerOnce() {
        val linked = currentState.value.linkedDevice ?: return
        val current = link ?: return
        val revoked = scanForPeer(current, PeerValidationScanMillis) { descriptor ->
            descriptor.revokesLink(linked)
        } ?: return

        if (currentState.value.paired) {
            forgetPairing()
        }
    }

    /**
     * Scans until [matches] accepts a descriptor or the window closes.
     *
     * The scan is cancelled as soon as something matches instead of running out the whole window,
     * because this is a background check and the caller has a session to start.
     */
    private suspend fun scanForPeer(
        current: SyncLink,
        timeoutMillis: Long,
        matches: (DeviceDescriptor) -> Boolean
    ): DiscoveredDevice? = coroutineScope {
        val found = CompletableDeferred<DiscoveredDevice?>()
        val job = launch {
            try {
                scanMutex.withLock {
                    current.discover(timeoutMillis = timeoutMillis) { device ->
                        if (matches(device.descriptor)) found.complete(device)
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // Validation and revocation are best effort: a failed scan must not replace the
                // screen's state with a transport error.
            } finally {
                found.complete(null)
            }
        }

        val result = found.await()
        job.cancel()
        result
    }

    /**
     * Finds the stored peer for a sync started without a picker row.
     *
     * The address from the pairing session cannot be reused because BLE addresses rotate. The
     * fingerprint in the advertisement is derived from the shared secret, so it is the stable way
     * to recognise the device the user already paired with.
     */
    private suspend fun findLinkedPeer(current: SyncLink): NearbyDevice? {
        val linked = sdk.getLinkedDevice() ?: return null
        return scanForPeer(current, PairedSyncScanMillis) { descriptor ->
            descriptor.isLinkedPeer(linked)
        }?.toNearbyDevice()
    }

    /** Accepts incoming sessions for as long as the link is up, one at a time. */
    private suspend fun listenForIncomingSessions(current: SyncLink) {
        scope.launch {
            while (true) {
                val transport = runCatching { current.accept() }.getOrNull() ?: return@launch
                try {
                    serveIncoming(transport)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (throwable: Throwable) {
                    fail(throwable)
                }
            }
        }
    }

    /**
     * Decides what kind of session just arrived by reading its first message.
     *
     * The initiator always speaks first, which is what makes this possible: a pairing hello and a
     * sync hello have different shapes, so no extra envelope or second characteristic is needed.
     */
    private suspend fun serveIncoming(transport: SyncTransport) {
        // A connection can arrive just as the user leaves. Without home or the sync screen there is
        // no one to approve a pairing code or an incoming request, so close it rather than raise a
        // prompt the user cannot see.
        if (!autoSyncSurfaceVisible()) {
            runCatching { transport.close() }
            return
        }

        val first = transport.readMessageText()
        val pairing = runCatching<PairingMessage?> { PairingMessageCodec.read(first) }.getOrElse { error ->
            if (error is SyncProtocolException.IncompatibleVersion) throw error
            null
        }

        if (pairing is PairingMessage.Hello) {
            servePairing(transport, pairing)
            return
        }

        if (pairing is PairingMessage.Unpair) {
            serveUnpair(transport, pairing)
            return
        }

        val hello = SyncMessageCodec.read(first) as? SyncMessage.Hello
            ?: throw SyncProtocolException.Unauthenticated
        serveSession(transport, hello)
    }

    /**
     * Applies a remote unpair, after checking that the sender really held the secret being revoked.
     *
     * The proof is what keeps a stranger from clearing the link just by finding the advertisement.
     * An already-unpaired receiver has nothing to clear and simply lets the sender time out.
     */
    private suspend fun serveUnpair(transport: SyncTransport, message: PairingMessage.Unpair) {
        val secret = sdk.getPairingSecret()
        val linked = sdk.getLinkedDevice()
        val fromLinkedDevice = linked == null || linked.deviceId == message.device.deviceId
        val authorized = secret != null &&
            fromLinkedDevice &&
            verifiesUnpair(secret = secret, message = message, receiverDeviceId = sdk.deviceId())

        try {
            if (!authorized) return

            runCatching {
                transport.open()
                FramedLink(transport).sendRaw(PairingMessageCodec.write(PairingMessage.Accept()))
            }
            forgetPairing()
        } finally {
            transport.close()
        }
    }

    /** Runs the receiving half of a pairing handshake. */
    private suspend fun servePairing(transport: SyncTransport, peerHello: PairingMessage.Hello) {
        // Pairing needs two people looking at two screens. The background service keeps the link
        // alive, but it must not raise a comparison the user cannot see, so an unpaired stranger is
        // rejected here just as it would be when no surface was open at all.
        val busy = currentState.value.isPairing || currentState.value.pairingPrompt != null
        if (!interactiveSurfaceVisible() || sdk.getPairingSecret() != null || busy) {
            runCatching {
                transport.open()
                FramedLink(transport).sendRaw(PairingMessageCodec.write(PairingMessage.Reject()))
            }
            transport.close()
            return
        }

        currentState.update { it.copy(isPairing = true) }
        val result = runCatching {
            runPairingSession(
                transport = transport,
                local = PairingMessage.Hello(
                    device = localDescriptor(sdk.getPairingSecret()),
                    nonce = randomNonce()
                ),
                peerHello = peerHello,
                onPeer = ::askPairingApproval,
                onPaired = ::rememberPairing
            )
        }

        currentState.update { it.copy(isPairing = false, pairingPrompt = null) }
        result
            .onSuccess { outcome ->
                if (outcome is PairingResult.Declined) {
                    currentState.update { it.copy(outcome = SyncOutcome.Declined) }
                }
            }
            .onFailure { fail(it) }
        stopLinkIfScreenLeft()
    }

    /**
     * Puts the session code on screen and waits for the user to compare it with the other device.
     *
     * Called on both sides of a pairing. The code is only meaningful if both people look at both
     * screens, which is why the answer is a deliberate tap rather than a timeout.
     */
    private suspend fun askPairingApproval(peer: DeviceDescriptor, code: String): Boolean {
        // Nobody is on the screen to compare the code, so decline instead of raising an invisible
        // prompt that would hold the peer until it times out.
        if (!screenVisible.value || currentState.value.isSyncing) return false

        val answer = CompletableDeferred<Boolean>()
        pendingPairingApproval = answer
        currentState.update {
            it.copy(pairingPrompt = PairingPrompt(device = peer.toNearbyDevice(), code = code))
        }

        return try {
            answer.await()
        } finally {
            pendingPairingApproval = null
            currentState.update { it.copy(pairingPrompt = null) }
        }
    }

    private fun answerPairing(accepted: Boolean) {
        pendingPairingApproval?.complete(accepted)
        currentState.update { it.copy(pairingPrompt = null) }
    }

    /** Stores the secret both sides now hold, and swaps the advertisement for the real fingerprint. */
    private suspend fun rememberPairing(peer: DeviceDescriptor, secret: ByteArray) {
        sdk.savePairingSecret(
            secret = secret,
            linkedDevice = LinkedDevice(
                deviceId = peer.deviceId,
                alias = peer.alias.ifBlank { LinkedDevice.DefaultAlias },
                fingerprint = deviceFingerprint(secret)
            )
        )
        currentState.update {
            it.copy(
                paired = true,
                linkedDevice = sdk.getLinkedDevice(),
                isAutoSyncActive = true,
                pairingPrompt = null,
                isPairing = false,
                outcome = null
            )
        }

        // Until now the advertisement carried the unpaired placeholder. Restarting it with the new
        // fingerprint lets the peer recognise this device on the scan that follows.
        runCatching { link?.start(localDescriptor(secret)) }
    }

    /**
     * Runs the receiving half of a session.
     *
     * The peer's request is put on screen and nothing crosses the link until the user answers, so a
     * refusal leaves both devices untouched.
     */
    private suspend fun serveSession(transport: SyncTransport, peerHello: SyncMessage.Hello) {
        val secret = sdk.getPairingSecret()
        if (secret == null) {
            // Say why this session cannot continue. Closing silently would look like a dropped link,
            // and the initiator would keep showing the peer as paired instead of clearing it.
            runCatching {
                transport.open()
                FramedLink(transport).sendRaw(
                    SyncMessageCodec.write(SyncMessage.Unpaired(device = localDescriptor(secret = null)))
                )
            }
            transport.close()
            fail(SyncProtocolException.Unauthenticated)
            return
        }

        val snapshot = sdk.exportSyncSnapshot()
        val answer = CompletableDeferred<Boolean>()
        pendingApproval = answer
        busy(SyncPhase.Connecting)

        // A paired peer that this app is already watching for is trusted to start the exchange.
        // The prompt remains for anyone else, including a device paired out of band but not yet
        // remembered as the linked peer, but only on the sync screen where it can be answered.
        val linked = currentState.value.linkedDevice
        val autoAccept = autoSyncSurfaceVisible() &&
            currentState.value.isAutoSyncActive &&
            linked != null &&
            peerHello.device.isSessionPeerOf(linked)
        val quiet = autoAccept || !screenVisible.value

        val result = runCatching {
            runSyncSession(
                transport = transport,
                local = localDescriptor(secret),
                secret = secret,
                snapshot = snapshot,
                request = null,
                onRequest = { request ->
                    // The surfaces can disappear between the connection arriving and the request
                    // reaching this point. Declining keeps the peer from waiting on a prompt that
                    // no one can see; home has no UI for an unknown peer either.
                    if (!autoSyncSurfaceVisible()) {
                        false
                    } else if (autoAccept) {
                        true
                    } else if (!screenVisible.value) {
                        false
                    } else {
                        currentState.update { it.copy(incomingRequest = request.toIncomingRequest()) }
                        answer.await()
                    }
                },
                peerHello = peerHello
            )
        }

        pendingApproval = null
        currentState.update { it.copy(incomingRequest = null, isIncomingRequestAnswered = true) }

        result
            .onSuccess { outcome -> finishSession(outcome, quiet = quiet) }
            .onFailure { error ->
                // An automatic session is not something the user asked for, so a failed one stays
                // silent. The initiator retries on its own; this side stays armed to accept it.
                if (quiet) silentFail() else fail(error)
            }
    }

    private fun answer(accepted: Boolean) {
        pendingApproval?.complete(accepted)
        currentState.update {
            it.copy(
                incomingRequest = null,
                isIncomingRequestAnswered = true,
                outcome = if (accepted) null else SyncOutcome.Declined
            )
        }
    }

    private fun selectDevice(deviceId: String) {
        currentState.update { it.copy(selectedDeviceId = deviceId) }
    }

    private fun syncNow() {
        val state = currentState.value
        if (state.isSyncing || state.isPairing) return
        if (!state.paired) {
            currentState.update { it.copy(outcome = SyncOutcome.Failed(SyncFailure.Unauthenticated)) }
            return
        }

        // A manual sync owns the radio for its duration. The automatic loop starts again from
        // finishSession once this one is done.
        stopAutoSync()

        // A linked peer is always found by its advertised fingerprint. Its BLE address rotates, so
        // reusing a picker row from an earlier session can point at an address that no longer
        // exists. Only an out-of-band pairing, which has no linked device yet, falls back to the
        // row the user picked.
        val linked = state.linkedDevice
        val selected = if (linked == null) {
            state.selectedDeviceId?.let { id ->
                state.nearbyDevices.firstOrNull { it.id == id }
            }
        } else {
            null
        }

        scope.launch {
            stopScanning()
            // Marked busy before opening the link so leaving the screen in that gap does not tear
            // down the link this session is about to use.
            busy(SyncPhase.Connecting)
            if (!ensureLink()) return@launch
            val current = link ?: run {
                fail(SyncTransportException.Disconnected("the link closed before the sync started"))
                return@launch
            }

            val device = if (linked != null) findLinkedPeer(current) else selected
            if (device == null) {
                fail(
                    if (linked != null) {
                        SyncFailure.DevicesNotCloseEnough
                    } else {
                        SyncFailure.NoDevicesNearby
                    }
                )
                return@launch
            }

            val secret = sdk.getPairingSecret()
            if (secret == null) {
                fail(SyncProtocolException.Unauthenticated)
                return@launch
            }

            val connected = runCatching { current.connectTo(device.id) }.getOrElse {
                fail(it)
                return@launch
            }

            val snapshot = sdk.exportSyncSnapshot()
            val descriptor = localDescriptor(secret)
            currentState.update { it.copy(phase = SyncPhase.Transferring) }

            runCatching {
                runSyncSession(
                    transport = connected,
                    local = descriptor,
                    secret = secret,
                    snapshot = snapshot,
                    request = SyncMessage.Request(
                        device = descriptor,
                        transactionCount = snapshot.transactions.size
                    ),
                    // Initiating, so a request arriving here would mean the roles were reversed; treating
                    // it as a refusal keeps a mislabelled peer from pushing data.
                    onRequest = { false }
                )
            }.onSuccess { outcome -> finishSession(outcome) }.onFailure { error ->
                val linked = currentState.value.linkedDevice
                if (error is SyncProtocolException.PeerUnpaired &&
                    linked != null &&
                    device.fingerprint == linked.fingerprint
                ) {
                    // The device we tried to sync with is the one stored as linked, and it has just
                    // said it no longer holds the secret. Clearing here avoids showing a dead link.
                    forgetPairing()
                } else {
                    fail(error)
                }
            }
        }
    }

    /**
     * Starts the automatic loop when this device is the initiator, or leaves the surface armed when
     * the peer is.
     *
     * Both sides need [SyncState.isAutoSyncActive] so the receiver can accept without a prompt, but
     * only the side chosen by [shouldInitiateAutoSync] scans. That is what lets both surfaces stay
     * open without racing each other.
     */
    private suspend fun startAutoSyncIfPossible(
        startDelayMillis: Long = AutoSyncStartDelayMillis
    ) = autoSyncStartMutex.withLock {
        val state = currentState.value
        val linked = state.linkedDevice ?: return@withLock
        if (!state.paired ||
            !state.liveSyncSupported ||
            !autoSyncSurfaceVisible() ||
            !hasNearbyDevicePermissions()
        ) {
            return@withLock
        }

        currentState.update { it.copy(isAutoSyncActive = true) }
        if (autoSyncJob?.isActive == true) return@withLock

        val localId = state.deviceId.ifBlank { sdk.deviceId() }
        if (!shouldInitiateAutoSync(localId, linked.deviceId)) return@withLock

        // LAZY so the field is assigned before the loop can finish and clear it. The identity check
        // in finally keeps an older loop from clearing a newer one.
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                autoSyncLoop(startDelayMillis)
            } finally {
                if (autoSyncJob === coroutineContext[Job]) {
                    autoSyncJob = null
                    currentState.update { it.copy(isAutoSyncActive = false) }
                }
            }
        }
        autoSyncJob = job
        job.start()
    }

    /**
     * Watches for the linked peer while home or the sync screen is open.
     *
     * A failed attempt is deliberately silent: the peer being out of range is the normal state, not
     * an error the user needs to dismiss. Once a session completes, the loop cools down before
     * scanning again so two idle devices are not in a permanent scan/connect cycle. Home polls less
     * often than the sync screen, because it tends to stay open much longer.
     */
    private suspend fun autoSyncLoop(startDelayMillis: Long) {
        delay(startDelayMillis)

        while (autoSyncSurfaceVisible()) {
            val state = currentState.value
            val linked = state.linkedDevice ?: return
            if (!state.paired) return
            if (!shouldInitiateAutoSync(state.deviceId.ifBlank { sdk.deviceId() }, linked.deviceId)) {
                return
            }

            if (state.isPairing || state.isPairingInProgress || state.isSyncing) {
                delay(AutoSyncBusyPollMillis)
                continue
            }

            val current = ensureAutoSyncLink() ?: return
            val device = findAutoSyncPeer(current)
            if (device == null) {
                delay(autoSyncRetryDelay())
                continue
            }

            val completed = runAutoSync(current, device)
            delay(if (completed) autoSyncCooldownDelay() else autoSyncRetryDelay())
        }
    }

    /** The sync screen is actively watched, so it may retry quickly; home and the service wait longer. */
    private fun autoSyncRetryDelay(): Long = when {
        screenVisible.value -> AutoSyncRetryMillis
        homeVisible.value -> HomeAutoSyncRetryMillis
        else -> BackgroundAutoSyncRetryMillis
    }

    private fun autoSyncCooldownDelay(): Long = when {
        screenVisible.value -> AutoSyncCooldownMillis
        homeVisible.value -> HomeAutoSyncCooldownMillis
        else -> BackgroundAutoSyncCooldownMillis
    }

    /** Opens the radio if it is not already up, without turning a failed attempt into an outcome. */
    private suspend fun ensureAutoSyncLink(): SyncLink? = linkMutex.withLock {
        link?.let { return@withLock it }
        try {
            startLink().also { listenForIncomingSessions(it) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Finds the linked peer, or notices that it has advertised the unpaired placeholder.
     *
     * Only automatic sync uses this variant: a peer that removed its secret should not keep this
     * surface scanning forever, but a manual attempt still reports the ordinary "not close enough"
     * failure until it actually sees the revocation.
     */
    private suspend fun findAutoSyncPeer(current: SyncLink): NearbyDevice? {
        val linked = sdk.getLinkedDevice() ?: return null
        val found = scanForPeer(current, PairedSyncScanMillis) { descriptor ->
            descriptor.isLinkedPeer(linked) || descriptor.revokesLink(linked)
        } ?: return null

        if (found.descriptor.revokesLink(linked)) {
            forgetPairing()
            return null
        }
        return found.toNearbyDevice()
    }

    /** Runs one automatic session and returns whether it completed, so the loop can pick a delay. */
    private suspend fun runAutoSync(current: SyncLink, device: NearbyDevice): Boolean {
        val secret = sdk.getPairingSecret() ?: return false
        busy(SyncPhase.Connecting)

        val connected = runCatching { current.connectTo(device.id) }.getOrElse {
            silentFail()
            return false
        }

        val snapshot = runCatching { sdk.exportSyncSnapshot() }.getOrElse {
            silentFail()
            return false
        }
        val descriptor = localDescriptor(secret)
        currentState.update { it.copy(phase = SyncPhase.Transferring) }

        val result = runCatching {
            runSyncSession(
                transport = connected,
                local = descriptor,
                secret = secret,
                snapshot = snapshot,
                request = SyncMessage.Request(
                    device = descriptor,
                    transactionCount = snapshot.transactions.size
                ),
                onRequest = { false }
            )
        }

        return result.fold(
            onSuccess = { outcome ->
                finishSession(outcome, quiet = true)
                true
            },
            onFailure = { error ->
                if (error is SyncProtocolException.PeerUnpaired) {
                    forgetPairing()
                } else {
                    silentFail()
                }
                false
            }
        )
    }

    /** Clears a failed automatic attempt without putting a card in front of the user. */
    private fun silentFail() {
        currentState.update { it.copy(isSyncing = false, phase = null, outcome = null) }
        stopLinkIfScreenLeft()
    }

    /** Stops the automatic loop unless a transfer is already using the radio. */
    private fun stopAutoSync() {
        // An active transfer is allowed to finish after the user leaves, as with a manual sync.
        // Its loop will notice the invisible surface and clear this flag on the way out.
        if (currentState.value.isSyncing) return

        autoSyncJob?.cancel()
        autoSyncJob = null
        currentState.update { it.copy(isAutoSyncActive = false) }
    }

    /** Stops the loop only when neither home nor the sync screen still needs it. */
    private fun stopAutoSyncIfHidden() {
        if (autoSyncSurfaceVisible()) return
        stopAutoSync()
    }

    /** Records a completed exchange, so the paired card can show when it last happened. */
    private suspend fun recordSyncCompleted() {
        val now = Clock.System.now().toEpochMilliseconds()
        runCatching { sdk.markSynced(now) }
        currentState.update { it.copy(lastSyncedAt = now) }
    }

    /**
     * Merges what the peer sent, or reports that there was nothing to do.
     *
     * @param quiet true for an automatic session: an "already up to date" result is not worth a
     *   card that would reappear every time the cooldown expires. A merge that added rows still
     *   shows its outcome, because that is useful information the user did not have to ask for.
     */
    private suspend fun finishSession(outcome: SyncSessionResult, quiet: Boolean = false) {
        try {
            when (outcome) {
                SyncSessionResult.Declined -> currentState.update {
                    it.copy(
                        isSyncing = false,
                        phase = null,
                        outcome = if (quiet) null else SyncOutcome.Declined
                    )
                }

                is SyncSessionResult.Completed -> {
                    rememberLinkedDevice(outcome.peer)
                    // The picker stops growing, but the link keeps advertising and serving. The peer may
                    // come back for another sync, or to report that it has unpaired. Visibility is what
                    // turns the radio off once the screen is gone.
                    stopScanning()
                    val snapshot = outcome.peerSnapshot
                    if (snapshot == null) {
                        recordSyncCompleted()
                        currentState.update {
                            it.copy(
                                isSyncing = false,
                                phase = null,
                                outcome = if (quiet) null else SyncOutcome.UpToDate
                            )
                        }
                    } else {
                        merge(snapshot, quiet = quiet)
                    }
                }
            }

            // A manual sync cancels the automatic loop, so this is where it comes back. The
            // cooldown avoids scanning again immediately after the user just synced. From an
            // automatic session this is a no-op: the loop that called us is still active.
            startAutoSyncIfPossible(startDelayMillis = AutoSyncCooldownMillis)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            // Storing the peer or merging its rows can fail after the exchange itself completed.
            // Report it like any other session failure so the busy state cannot outlive the transfer.
            fail(throwable)
        } finally {
            // If the user left during the transfer, this is the point where the radio is no longer
            // needed. A visible screen keeps advertising for the next session, as before.
            stopLinkIfScreenLeft()
        }
    }

    /**
     * Records who this installation is paired with, once that peer has proved it holds the secret.
     *
     * Written only after an authenticated session, so an unauthorised device that merely advertises
     * nearby cannot name itself in the sync screen. The alias follows the peer's own advertisement, so
     * renaming a device on the other end updates the label here on the next successful sync.
     */
    private suspend fun rememberLinkedDevice(peer: DeviceDescriptor) {
        if (peer.deviceId == sdk.deviceId()) return

        sdk.savePairingSecret(
            secret = requireSecret(),
            linkedDevice = LinkedDevice(
                deviceId = peer.deviceId,
                alias = peer.alias.ifBlank { LinkedDevice.DefaultAlias },
                fingerprint = peer.fingerprint
            )
        )
        currentState.update { it.copy(linkedDevice = sdk.getLinkedDevice()) }
    }

    /**
     * Desktop and web have no duplex link, so the same sealed payload is handed over out of band.
     * Because the payload and its signature are identical to the Bluetooth path, a code copied from
     * the desktop is interchangeable with a snapshot received over BLE.
     */
    private fun export() {
        scope.launch {
            busy(SyncPhase.Transferring)
            val outgoing = runCatching { SyncPayloadCodec.seal(requireSecret(), sdk.exportSyncSnapshot()) }
                .getOrElse {
                    fail(it)
                    return@launch
                }
            currentState.update { it.copy(isSyncing = false, phase = null, outgoingCode = outgoing) }
            sideEffect.send(SyncSideEffect.CopyToClipboard(outgoing))
        }
    }

    private fun import(code: String) {
        scope.launch {
            val opened = runCatching { SyncPayloadCodec.open(requireSecret(), code.trim()) }
                .getOrElse {
                    fail(it)
                    return@launch
                }
            merge(opened)
        }
    }

    private suspend fun merge(snapshot: SyncSnapshot, quiet: Boolean = false) {
        currentState.update { it.copy(phase = SyncPhase.Merging) }
        val result = sdk.importSyncSnapshot(snapshot)
        val outcome = when (result) {
            // Each device contributes only its own rows, so "received" is the peer's ledger, not the
            // number of changes. Rows the peer sent but does not own are not counted as received.
            is SyncImportResult.Merged -> if (result.stats.applied == 0) {
                SyncOutcome.UpToDate
            } else {
                SyncOutcome.Merged(applied = result.stats.applied)
            }

            SyncImportResult.SameDevice -> SyncOutcome.UpToDate
        }
        recordSyncCompleted()
        currentState.update {
            it.copy(
                isSyncing = false,
                phase = null,
                outcome = if (quiet && outcome == SyncOutcome.UpToDate) null else outcome
            )
        }
    }

    private fun unpair() {
        scope.launch {
            // Captured before the secret is cleared: the old secret is what lets the peer verify that
            // this is a real revocation from the device it paired with, not a stranger's spoof.
            val secret = sdk.getPairingSecret()
            val linked = sdk.getLinkedDevice()

            stopAutoSync()
            stopScanning()
            forgetPairing()
            currentState.update { it.copy(nearbyDevices = emptyList(), selectedDeviceId = null) }

            if (!isLiveSyncSupported() || !hasNearbyDevicePermissions()) return@launch
            if (!ensureLink()) return@launch

            // Best effort. If the peer is not nearby the local link is still gone, and the peer will
            // notice the next time it scans or tries to sync.
            if (secret != null && linked != null) {
                notifyPeerOfUnpair(secret = secret, linked = linked)
            }
        }
    }

    /** Drops the pairing locally and advertises the unpaired placeholder on the existing link. */
    private suspend fun forgetPairing() {
        stopAutoSync()
        // A prompt that was waiting on the old link has nothing left to authorize. Releasing it as a
        // refusal keeps a pairing or sync session from sitting on screen after the link is gone.
        pendingPairingApproval?.complete(false)
        pendingApproval?.complete(false)
        pendingPairingApproval = null
        pendingApproval = null

        sdk.clearPairingSecret()
        currentState.update {
            it.copy(
                paired = false,
                linkedDevice = null,
                lastSyncedAt = null,
                isAutoSyncActive = false,
                isSyncing = false,
                phase = null,
                isPairingInProgress = false,
                pairingCode = null,
                pairingPrompt = null,
                isPairing = false,
                incomingRequest = null,
                isIncomingRequestAnswered = true,
                outgoingCode = null,
                outcome = null
            )
        }

        // The advertisement still carries the old fingerprint, which no longer names a secret this
        // device holds. Restarting it with the unpaired placeholder keeps the picker honest.
        runCatching { link?.start(localDescriptor(secret = null)) }
    }

    /**
     * Tells the peer that this device has removed their shared secret.
     *
     * The peer is found by its advertised fingerprint rather than by a stored address: BLE addresses
     * rotate, while the fingerprint is exactly the public half of the secret being revoked.
     */
    private suspend fun notifyPeerOfUnpair(secret: ByteArray, linked: LinkedDevice) {
        val current = link ?: return
        if (link !== current) return

        val target = scanForPeer(current, UnpairNotifyScanMillis) { descriptor ->
            descriptor.isLinkedPeer(linked)
        } ?: return
        // The screen may have been left during the scan, which stops the link this target came from.
        if (link !== current) return

        val transport = runCatching { current.connectTo(target.id) }.getOrNull() ?: return
        try {
            transport.open()
            val framed = FramedLink(transport)
            val local = localDescriptor(secret = null)
            framed.sendRaw(
                PairingMessageCodec.write(
                    PairingMessage.Unpair(
                        device = local,
                        proof = unpairProof(
                            secret = secret,
                            senderDeviceId = local.deviceId,
                            receiverDeviceId = linked.deviceId
                        )
                    )
                )
            )
            // The ack is useful but not required: the write above already reached the peer's server.
            withTimeoutOrNull(UnpairAckTimeoutMillis) { framed.readRaw() }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // Best effort, as above.
        } finally {
            runCatching { transport.close() }
        }
    }

    /**
     * Who this device presents itself as, both in the advertisement and in the handshake.
     *
     * [descriptor] has to be rebuilt per session rather than cached, because the fingerprint is derived
     * from the current secret and would be stale after re-pairing. While nothing is paired there is no
     * secret to derive it from, so a fixed placeholder is published: it is only a label in the picker,
     * and the pairing handshake replaces it with the real fingerprint.
     */
    private suspend fun localDescriptor(secret: ByteArray?): DeviceDescriptor = DeviceDescriptor(
        deviceId = sdk.deviceId(),
        alias = sdk.deviceAlias().ifBlank { deviceDisplayName() },
        model = deviceModel(),
        type = DeviceType.Mobile,
        fingerprint = secret?.let(::deviceFingerprint) ?: UnpairedFingerprint
    )

    /**
     * Opens the link if it is not open yet and (re)starts advertising.
     *
     * The existing link is reused rather than replaced: the GATT server and its accept loop belong to
     * it, and starting a second one would leave the first advertising until its own timeout.
     */
    private suspend fun startLink(): SyncLink {
        val current = link ?: createSyncLink()
        current.start(localDescriptor(sdk.getPairingSecret()))
        link = current
        return current
    }

    private suspend fun requireSecret(): ByteArray =
        sdk.getPairingSecret() ?: throw SyncProtocolException.Unauthenticated

    private fun busy(phase: SyncPhase) {
        currentState.update { it.copy(isSyncing = true, phase = phase, outcome = null) }
    }

    private fun fail(throwable: Throwable) = fail(throwable.toSyncFailure())

    private fun fail(failure: SyncFailure) {
        currentState.update {
            it.copy(
                isSyncing = false,
                phase = null,
                outcome = SyncOutcome.Failed(failure)
            )
        }
        stopLinkIfScreenLeft()

        // A failed manual attempt should not leave automatic sync switched off for the rest of the
        // visit: retry silently, so the exchange happens by itself once the peer comes back.
        if (autoSyncSurfaceVisible()) {
            scope.launch { startAutoSyncIfPossible(startDelayMillis = AutoSyncRetryMillis) }
        }
    }

    private fun Throwable.toSyncFailure(): SyncFailure = when (this) {
        is SyncProtocolException.Unauthenticated,
        is SyncProtocolException.PeerUnpaired -> SyncFailure.Unauthenticated

        is SyncProtocolException.IncompatibleVersion -> SyncFailure.Incompatible
        is SyncProtocolException.MessageTooLarge,
        is SyncProtocolException.MalformedChunk,
        is SyncProtocolException.MissingChunk -> SyncFailure.Transport

        is SyncDiscoveryException.Unavailable -> when (reason) {
            SyncUnavailableReason.BluetoothUnusable -> SyncFailure.BluetoothUnusable
            SyncUnavailableReason.NoDevicesNearby -> SyncFailure.NoDevicesNearby
        }

        is SyncTransportException.NotReachable -> SyncFailure.DevicesNotCloseEnough
        is SyncTransportException -> SyncFailure.Transport
        is IllegalArgumentException -> SyncFailure.UnreadableCode
        else -> SyncFailure.Unknown
    }
}

/**
 * Adds a sighting, replacing every previous sighting of the same physical device.
 *
 * The first position is kept so rows do not jump while a scan refreshes their address, and any
 * duplicates that already accumulated collapse into that one row.
 */
internal fun List<NearbyDevice>.withNearbyDevice(device: NearbyDevice): List<NearbyDevice> {
    val index = indexOfFirst { it.deviceId == device.deviceId }
    if (index == -1) return this + device

    return buildList(size) {
        this@withNearbyDevice.forEachIndexed { position, existing ->
            when {
                position == index -> add(device)
                existing.deviceId == device.deviceId -> Unit
                else -> add(existing)
            }
        }
    }
}

private fun DiscoveredDevice.toNearbyDevice() = NearbyDevice(
    id = id,
    deviceId = descriptor.deviceId,
    alias = descriptor.alias,
    model = descriptor.model,
    type = descriptor.type,
    fingerprint = descriptor.fingerprint
)

private fun DeviceDescriptor.toNearbyDevice() = NearbyDevice(
    id = deviceId,
    deviceId = deviceId,
    alias = alias,
    model = model,
    type = type,
    fingerprint = fingerprint
)

private fun IncomingSyncRequest.toIncomingRequest() = IncomingRequest(
    device = NearbyDevice(
        id = device.deviceId,
        deviceId = device.deviceId,
        alias = device.alias,
        model = device.model,
        type = device.type,
        fingerprint = device.fingerprint
    ),
    transactionCount = transactionCount
)

/**
 * Whether an advertised descriptor is the device stored as linked.
 *
 * Advertisements only carry the first four bytes of the id, so the prefix is the stable part to
 * compare; no full id ever reaches the scan result.
 */
private fun DeviceDescriptor.sharesDeviceIdWith(linked: LinkedDevice): Boolean =
    deviceId.isNotEmpty() &&
        deviceId.length <= DescriptorCodec.DeviceIdHexLength &&
        linked.deviceId.startsWith(deviceId, ignoreCase = true)

/** The linked peer, still holding the same secret: the only device an unpair notice may target. */
private fun DeviceDescriptor.isLinkedPeer(linked: LinkedDevice): Boolean =
    sharesDeviceIdWith(linked) && fingerprint.equals(linked.fingerprint, ignoreCase = true)

/**
 * Whether a session hello belongs to the stored peer.
 *
 * A hello carries the full id, unlike an advertisement, so [sharesDeviceIdWith] would reject it for
 * being longer than the advertised prefix. Matching the full id first and falling back to the prefix
 * keeps both message shapes working.
 */
internal fun DeviceDescriptor.isSessionPeerOf(linked: LinkedDevice): Boolean =
    fingerprint.equals(linked.fingerprint, ignoreCase = true) &&
        (deviceId.equals(linked.deviceId, ignoreCase = true) || sharesDeviceIdWith(linked))

/** The linked peer after it has replaced its fingerprint with the unpaired placeholder. */
private fun DeviceDescriptor.revokesLink(linked: LinkedDevice): Boolean =
    sharesDeviceIdWith(linked) &&
        linked.fingerprint != UnpairedFingerprint &&
        fingerprint == UnpairedFingerprint

private const val ScanWindowMillis = 15_000L

/** Settling time between closing the pairing link and opening the first sync link on the same peer. */
private const val PairingToSyncDelayMillis = 250L

/** Short enough not to hold the picker up, long enough to see a peer that is already advertising. */
private const val PeerValidationScanMillis = 2_000L

/** A paired peer is already advertising; this is long enough to catch it without feeling stuck. */
private const val PairedSyncScanMillis = 15_000L

/** Let the screen settle and the other device finish its own entry scan before taking the radio. */
private const val AutoSyncStartDelayMillis = 1_500L

/** Re-check a busy screen often enough to start as soon as a manual transfer ends. */
private const val AutoSyncBusyPollMillis = 1_000L

/** Silence between failed or fruitless scans; the peer being out of range is normal. */
private const val AutoSyncRetryMillis = 4_000L

/** Wait after a successful exchange so two idle screens are not in a permanent sync loop. */
private const val AutoSyncCooldownMillis = 30_000L

/**
 * Home stays open for much longer than the sync screen, so it checks less often.
 *
 * It still catches up within a few seconds once both phones have home open; scanning every few
 * seconds forever would drain the battery for no benefit.
 */
private const val HomeAutoSyncRetryMillis = 20_000L

private const val HomeAutoSyncCooldownMillis = 60_000L

/**
 * Background scans are the most expensive ones: they run while the user is not watching, often with
 * the screen off. They are deliberately slower than the home ones while still catching a peer that
 * comes into range within a couple of minutes.
 */
private const val BackgroundAutoSyncRetryMillis = 60_000L

private const val BackgroundAutoSyncCooldownMillis = 5 * 60_000L

/** A revocation is useful as soon as it is sent, so this window is deliberately brief. */
private const val UnpairNotifyScanMillis = 3_000L

private const val UnpairAckTimeoutMillis = 1_000L

/** Published while no secret exists. Only a label: pairing replaces it with the real fingerprint. */
private const val UnpairedFingerprint = "000000"
