#!/usr/bin/env python3
"""M6-106C U3c: typed ABI v1 and immutable host-ticket binding in all actual adapters."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
src = root / "app/src/main/java/com/rexmee/app"
contracts = (src / "core/plugins/HostCapabilityContracts.kt").read_text()
dispatcher = (src / "core/plugins/HostCapabilityDispatcher.kt").read_text()
metadata = (src / "core/MetadataCapabilityHost.kt").read_text()
ui = (src / "ui/MainActivity.kt").read_text()
panel = (src / "ui/ExtensionPluginManagementPanel.kt").read_text()
tests = (root / "app/src/test/java/com/rexmee/app/core/plugins/HostCapabilityContractsU3cTest.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()
for s in (
    "sealed interface HostCapabilityInput", "sealed interface HostCapabilityOutput",
    "data class Site(", "data class DriveWebsite(", "data class MetadataRead(",
    "data class Filename(", "data class SelectedMedia(", "data class I32Binary(",
    "data class FilenameResult(", "data class StreamResult(", "data class I32Result(",
    "fun inputValid(", "fun outputValid(", "output.pluginId == ticket.providerKey",
    "output.originalName == input.name", "output.fileName == input.name",
    "output.packageHash == ticket.packageEvidence", "output.isolatedPid > 0",
):
    assert s in contracts, s
for s in (
    "private val pending = mutableMapOf<Long, HostInvocationTicket>()",
    "private val typedInputs = mutableMapOf<Long, HostCapabilityInput>()",
    "pending[id] = ticket", "pending[ticket.requestId] != ticket",
    "if (pending[ticket.requestId] == ticket)",
    "activeInput != ticket.input",
    "fun authorizeTyped(", "fun beginTyped(", "fun completeTyped(",
    "fun <T> executeTypedRead(", "HostCapabilityContracts.outputValid(",
    "if (clock() - ticket.startNanos > ticket.timeoutNanos) return false",
):
    assert s in dispatcher, s
assert "gate.executeTypedRead(" in metadata
assert "HostCapabilityInput.MetadataRead(capability.id)" in metadata
for s in (
    "capabilityDispatcher.authorizeTyped(", "HostCapabilityInput.Site(",
    "HostCapabilityInput.DriveWebsite(url)", "capabilityDispatcher.beginTyped(",
    "HostCapabilityInput.SelectedMedia(entry.fid, entry.name)",
    "capabilityDispatcher.completeTyped(ticket,",
    "HostCapabilityOutput.StreamResult(",
    "capabilityDispatcher.cancelTyped(ticket)"
):
    assert s in ui, s
for s in (
    "dispatcher.beginTyped(", "HostCapabilityInput.Filename(input)",
    "HostCapabilityInput.I32Binary(first, second)",
    "dispatcher.completeTyped(ticket,", "HostCapabilityOutput.FilenameResult(",
    "HostCapabilityOutput.I32Result(", "dispatcher.cancelTyped(ticket)"
):
    assert s in panel, s
for name in (
    "typedInputsAllowOnlyBoundedKnownVersionOneHostRoutes",
    "allSelectedSiteDriveAndMetadataRequestsPassThroughOriginalHostPermissions",
    "signedFilenameContractRequiresSameInputProviderAndValidBoundedOutput",
    "selectedStreamAndWasmHaveDifferentContractsAndPermissions",
    "forgingATicketCannotExtendTimeoutConsumeAnotherRequestOrCancelIt",
    "routePermissionMatrixNeverIntroducesCloudWriteOrRemoteCode",
):
    assert name in tests, name
assert int(next(line.split("=", 1)[1].strip() for line in gradle.splitlines()
                if line.strip().startswith("versionCode ="))) >= 182
assert 'versionName = "0.7.' in gradle
assert "python3 tests/check-m6-106c-u3c-contracts.py" in workflow
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
print("PASS U3c: host ABI envelopes, immutable tickets, permission matrix and real adapter gates")
