// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop

import yuphy.desktop.application.bb.bbCompatibilityTests
import yuphy.desktop.application.bb.bbGateTests
import yuphy.desktop.application.bb.bbGuidanceTests
import yuphy.desktop.application.bb.bbLogTests
import yuphy.desktop.application.bb.bbMirrorTests
import yuphy.desktop.application.bb.bbRecoveryTests
import yuphy.desktop.application.bb.bbStabilityTests
import yuphy.desktop.application.bb.bbTaskTests
import yuphy.desktop.application.bb.bbTeamTests
import yuphy.desktop.application.bb.bbTokenUsageTests
import yuphy.desktop.application.bb.fileMirrorTests
import yuphy.desktop.application.chat.accessTests
import yuphy.desktop.application.chat.blockDecisionTests
import yuphy.desktop.application.chat.chatExportTests
import yuphy.desktop.application.chat.chatLibraryTests
import yuphy.desktop.application.chat.chatSavingTests
import yuphy.desktop.application.chat.chatTests
import yuphy.desktop.application.chat.codexTests
import yuphy.desktop.application.chat.languageTests
import yuphy.desktop.application.chat.messageDraftTests
import yuphy.desktop.application.chat.messageQueueTests
import yuphy.desktop.application.chat.oneTimeAccessTests
import yuphy.desktop.application.chat.requestEditTests
import yuphy.desktop.application.chat.teamSelectionTests
import yuphy.desktop.application.chat.teamTests
import yuphy.desktop.application.chat.tokenHistoryTests
import yuphy.desktop.application.chat.userQuestionTests
import yuphy.desktop.application.editor.blockReviewTests
import yuphy.desktop.application.editor.diffBlockTests
import yuphy.desktop.application.editor.documentRefreshTests
import yuphy.desktop.application.editor.fileDraftTests
import yuphy.desktop.application.editor.projectSearchTests
import yuphy.desktop.application.editor.reviewLinesTests
import yuphy.desktop.application.git.branchTests
import yuphy.desktop.application.git.commitSelectionTests
import yuphy.desktop.application.git.commitTests
import yuphy.desktop.application.git.gitFlowTests
import yuphy.desktop.application.git.historyTests
import yuphy.desktop.application.git.overlapTests
import yuphy.desktop.application.git.parallelTaskTests
import yuphy.desktop.application.git.taskOverlapTests
import yuphy.desktop.application.git.taskReviewTests
import yuphy.desktop.application.git.worktreeTests
import yuphy.desktop.application.project.agentReviewTests
import yuphy.desktop.application.project.bbExecutionTests
import yuphy.desktop.application.project.bbWorkspaceTests
import yuphy.desktop.application.project.documentTests
import yuphy.desktop.application.project.gateTests
import yuphy.desktop.application.project.platformTests
import yuphy.desktop.application.project.projectTests
import yuphy.desktop.application.project.sharedContextTests
import yuphy.desktop.application.project.specificationTests
import yuphy.desktop.application.project.taskCatalogTests
import yuphy.desktop.application.project.taskDependencyTests
import yuphy.desktop.application.project.taskLifecycleTests
import yuphy.desktop.application.project.trialActionTests
import yuphy.desktop.application.project.trialTests
import yuphy.desktop.application.project.workspaceSessionTests
import yuphy.desktop.application.settings.installedSkillsTests
import yuphy.desktop.domain.bb.bbDomainTests
import yuphy.desktop.domain.git.branchNameTests
import yuphy.desktop.domain.git.platformLinkTests
import yuphy.desktop.domain.settings.feedbackTests
import yuphy.desktop.domain.team.taskTokensTests
import yuphy.desktop.domain.text.fileMatchesTests
import yuphy.desktop.domain.text.textTests
import yuphy.desktop.infrastructure.bb.bbConnectionsTests
import yuphy.desktop.infrastructure.bb.wslWorkspaceTests
import yuphy.desktop.infrastructure.settings.settingsTests
import yuphy.desktop.infrastructure.system.homeFolderTests
import yuphy.desktop.infrastructure.system.logFileTests
import yuphy.desktop.infrastructure.system.officeLayoutTests
import yuphy.desktop.infrastructure.system.systemTests
import yuphy.desktop.testing.Bench
import yuphy.desktop.ui.agents.avatarTests
import yuphy.desktop.ui.agents.roundPanelTests
import yuphy.desktop.ui.agents.studioTests
import yuphy.desktop.ui.bb.questionDraftTests
import yuphy.desktop.ui.chat.accessMenuTests
import yuphy.desktop.ui.chat.answerFileTests
import yuphy.desktop.ui.chat.answerSelectionTests
import yuphy.desktop.ui.chat.queuePanelTests
import yuphy.desktop.ui.chat.recoveryHintTests
import yuphy.desktop.ui.chat.requestEditorTests
import yuphy.desktop.ui.chat.tokenCardTests
import yuphy.desktop.ui.editor.diffNavigationTests
import yuphy.desktop.ui.editor.documentViewTests
import yuphy.desktop.ui.editor.draftAppearanceTests
import yuphy.desktop.ui.editor.draftEditorTests
import yuphy.desktop.ui.editor.fileFindTests
import yuphy.desktop.ui.editor.reviewTests
import yuphy.desktop.ui.frame.panelTests
import yuphy.desktop.ui.frame.searchWindowTests
import yuphy.desktop.ui.git.commitPanelTests
import yuphy.desktop.ui.git.historyNavigationTests
import yuphy.desktop.ui.git.legendTests
import yuphy.desktop.ui.pulls.platformWindowTests
import yuphy.desktop.ui.settings.bbMachineFieldTests
import yuphy.desktop.ui.settings.codexModelTests
import yuphy.desktop.ui.settings.feedbackWindowTests
import yuphy.desktop.ui.settings.teamPageTests
import yuphy.desktop.ui.side.projectFileDragTests
import yuphy.desktop.ui.tasks.acceptanceTests
import yuphy.desktop.ui.tasks.assignmentMenuTests
import yuphy.desktop.ui.tasks.bbFolderPanelTests
import yuphy.desktop.ui.tasks.bbPreviewTests
import yuphy.desktop.ui.tasks.contextPanelTests
import yuphy.desktop.ui.tasks.dependencyBoardTests
import yuphy.desktop.ui.tasks.developmentTests
import yuphy.desktop.ui.tasks.gatePanelTests
import yuphy.desktop.ui.tasks.overlapWatchTests
import yuphy.desktop.ui.tasks.reviewerPanelTests
import yuphy.desktop.ui.tasks.specWindowTests
import yuphy.desktop.ui.tasks.trialPanelTests
import yuphy.desktop.ui.theme.appearanceTests
import yuphy.engine.common.Lang
import yuphy.engine.testing.FakeProvider
import yuphy.engine.testing.TestRun

/**
 * Everything but the window, topic by topic. Those that get the bench share its project, so their
 * order matters.
 */
fun main(args: Array<String>) {
    Lang.set("en")
    val group = if (args.isEmpty()) "all" else args.single()
    require(group in listOf("all", "integration", "workspace"))
    if (group != "integration") projectChecks()
    if (group != "workspace") integrationChecks()
    if (group != "integration") workspaceChecks()
    TestRun.finish()
}

private fun projectChecks() {
    architectureTests()
    repositoryTests()
    worktreeTests()
    yuphy.desktop.application.git.gitQueriesTests()
    taskReviewTests()
    taskOverlapTests()
    yuphy.desktop.application.project.taskPageTests()
    yuphy.desktop.application.project.analysisTests()
    yuphy.desktop.domain.git.pullTests()
    yuphy.desktop.application.project.pullActionTests()
    yuphy.desktop.infrastructure.github.githubPullTests()
    dependencyBoardTests()
    bbFolderPanelTests()
    bbPreviewTests()
    trialPanelTests()
    gatePanelTests()
    reviewerPanelTests()
    contextPanelTests()
    overlapWatchTests()
    parallelTaskTests()
    taskCatalogTests()
    yuphy.desktop.application.project.planningTests()
    taskLifecycleTests()
    bbWorkspaceTests()
    wslWorkspaceTests()
    bbExecutionTests()
    taskDependencyTests()
    sharedContextTests()
    platformLinkTests()
    platformTests()
    platformWindowTests()
}

private fun integrationChecks() {
    trialTests()
    gateTests()
    agentReviewTests()
    specificationTests()
    specWindowTests()
    assignmentMenuTests()
    developmentTests()
    yuphy.desktop.application.project.workflowTests()
    yuphy.desktop.ui.tasks.workflowPanelTests()
    yuphy.desktop.application.project.codingTests()
    yuphy.desktop.application.project.exactEditTests()
    yuphy.desktop.ui.tasks.editDeskTests()
    yuphy.desktop.application.project.workingTests()
    yuphy.desktop.application.project.repairTests()
    yuphy.desktop.ui.tasks.dashboardTests()
    trialActionTests()
    acceptanceTests()
}

private fun workspaceChecks() {
    feedbackTests()
    feedbackWindowTests()
    teamPageTests()
    projectFileDragTests()
    userQuestionTests()
    questionDraftTests()
    messageQueueTests()
    chatLibraryTests()
    workspaceSessionTests()
    yuphy.desktop.ui.system.projectChooserTests()
    yuphy.desktop.application.editor.projectEntryTests()
    yuphy.desktop.ui.frame.projectWindowTests()
    yuphy.desktop.application.git.commitOutputTests()
    chatSavingTests()
    commitSelectionTests()
    chatExportTests()
    bbGuidanceTests()
    bbCompatibilityTests()
    bbStabilityTests()
    bbRecoveryTests()
    codexTests()
    codexModelTests()
    bbMachineFieldTests()
    settingsTests()
    installedSkillsTests()
    systemTests()
    officeLayoutTests()
    logFileTests()
    homeFolderTests()
    textTests()
    fileMatchesTests()
    bbDomainTests()
    branchNameTests()
    bbConnectionsTests()
    bbLogTests()
    bbTokenUsageTests()
    taskTokensTests()
    tokenCardTests()
    bbTeamTests()
    bbTaskTests()
    bbGateTests()
    fileMirrorTests()
    recoveryHintTests()
    bbMirrorTests()

    val bench = Bench(FakeProvider(0))
    tokenHistoryTests(bench)
    requestEditTests(bench)
    messageDraftTests(bench)
    answerSelectionTests()
    answerFileTests()
    requestEditorTests(bench)
    queuePanelTests(bench)
    appearanceTests(bench)
    studioTests()
    avatarTests()
    roundPanelTests()
    panelTests(bench)
    projectSearchTests(bench)
    fileDraftTests(bench)
    searchWindowTests()
    legendTests()
    historyNavigationTests()
    commitPanelTests()
    reviewLinesTests()
    reviewTests()
    blockReviewTests()
    blockDecisionTests()
    diffBlockTests()
    diffNavigationTests()
    fileFindTests()
    documentViewTests()
    documentRefreshTests()
    draftEditorTests()
    draftAppearanceTests()
    accessTests(bench)
    accessMenuTests(bench)
    chatTests(bench)
    teamTests(bench)
    teamSelectionTests()
    projectTests(bench)
    commitTests(bench)
    branchTests(bench)
    gitFlowTests(bench)
    historyTests(bench)
    overlapTests(bench)
    documentTests(bench)
    oneTimeAccessTests(bench)
    languageTests(bench)
    bench.close()
}
