package com.programmersbox.kmpuiviews.presentation.components.storagegate

import kotlin.test.Test
import kotlin.test.assertEquals

class GatePhaseTest {

    @Test
    fun checkingIsHidden() = assertEquals(GatePhase.Hidden, nextGatePhase(GatePhase.Hidden, StorageAccess.Checking))

    @Test
    fun lockedToGrantedUnlocks() = assertEquals(GatePhase.Unlocking, nextGatePhase(GatePhase.Locked, StorageAccess.Granted))

    @Test
    fun lockedToPartialUnlocks() = assertEquals(GatePhase.Unlocking, nextGatePhase(GatePhase.Locked, StorageAccess.Partial))

    @Test
    fun hiddenToGrantedOpensDirectly() = assertEquals(GatePhase.Open, nextGatePhase(GatePhase.Hidden, StorageAccess.Granted))

    @Test
    fun unlockingIgnoresPartialToGranted() = assertEquals(GatePhase.Unlocking, nextGatePhase(GatePhase.Unlocking, StorageAccess.Granted))

    @Test
    fun openToAskLocks() = assertEquals(GatePhase.Locked, nextGatePhase(GatePhase.Open, StorageAccess.Ask))
}
