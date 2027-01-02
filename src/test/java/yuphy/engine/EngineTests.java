// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine;

import yuphy.engine.agent.AgentTest;
import yuphy.engine.agent.AnalysisTest;
import yuphy.engine.agent.CommandRoundTest;
import yuphy.engine.agent.EvidenceTest;
import yuphy.engine.agent.FailureTest;
import yuphy.engine.agent.MemoryTest;
import yuphy.engine.agent.OfficeAnalysisTest;
import yuphy.engine.agent.PdfAnalysisTest;
import yuphy.engine.agent.SecretFlowTest;
import yuphy.engine.agent.TeamConsentTest;
import yuphy.engine.agent.TeamTest;
import yuphy.engine.agent.ToolBatchTest;
import yuphy.engine.commit.CommitSecretsTest;
import yuphy.engine.commit.CommitTest;
import yuphy.engine.document.office.OfficePreviewTest;
import yuphy.engine.document.pdf.PdfPreviewTest;
import yuphy.engine.file.FileTest;
import yuphy.engine.file.Folders;
import yuphy.engine.git.GitInfoTest;
import yuphy.engine.llm.CodexCatalogTest;
import yuphy.engine.llm.CodexErrorsTest;
import yuphy.engine.llm.EffortsTest;
import yuphy.engine.llm.LlmClientTest;
import yuphy.engine.llm.MaterialRouteTest;
import yuphy.engine.llm.RequestContractTest;
import yuphy.engine.material.MaterialTest;
import yuphy.engine.material.TransferTest;
import yuphy.engine.mcp.McpConsentTest;
import yuphy.engine.mcp.McpPolicyTest;
import yuphy.engine.mcp.McpTest;
import yuphy.engine.mcp.TaskMcpTest;
import yuphy.engine.process.CommandEnvironmentTest;
import yuphy.engine.skill.SkillsTest;
import yuphy.engine.testing.Fixtures;
import yuphy.engine.testing.TestRun;
import yuphy.engine.tool.DocumentsTest;
import yuphy.engine.tool.ReadBoundaryTest;
import yuphy.engine.tool.ToolsTest;

import java.io.IOException;

/**
 * All the tests of the engine: {@code java -ea -cp <classes>:<libraries> yuphy.engine.EngineTests}.
 */
public final class EngineTests {
    private EngineTests() {}

    public static void main(String[] args) throws IOException {
        LlmClientTest.run();
        MaterialRouteTest.run();
        RequestContractTest.run();
        yuphy.engine.llm.ResponsesTest.run();
        yuphy.engine.agent.ResponsesAnalysisTest.run();
        AnalysisTest.run();
        EvidenceTest.run();
        PdfAnalysisTest.run();
        OfficeAnalysisTest.run();
        yuphy.engine.agent.TableAnalysisTest.run();
        CodexCatalogTest.run();
        CodexErrorsTest.run();
        EffortsTest.run();
        AgentTest.run();
        ToolBatchTest.run();
        SecretFlowTest.run();
        FileTest.run();
        ToolsTest.run();
        MaterialTest.run();
        TransferTest.run();
        AttachmentSafetyTest.run();
        ReadBoundaryTest.run();
        DocumentsTest.run();
        OfficePreviewTest.run();
        PdfPreviewTest.run();
        TeamTest.run();
        TeamConsentTest.run();
        CommandRoundTest.run();
        CommandEnvironmentTest.run();
        MemoryTest.run();
        SkillsTest.run();
        McpTest.run();
        McpConsentTest.run();
        TaskMcpTest.run();
        McpPolicyTest.run();
        CommitTest.run();
        CommitSecretsTest.run();
        FailureTest.run();
        GitInfoTest.run();
        AgentEngineTest.run();
        Folders.delete(Fixtures.TMP);
        TestRun.finish();
    }
}
