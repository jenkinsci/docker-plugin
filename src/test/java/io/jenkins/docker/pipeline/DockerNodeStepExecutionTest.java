/*
 * The MIT License
 *
 * Copyright (c) 2017, CloudBees, Inc.
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */

package io.jenkins.docker.pipeline;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.nirima.jenkins.plugins.docker.DockerCloud;
import hudson.model.Result;
import hudson.model.queue.QueueTaskFuture;
import io.jenkins.docker.client.DockerAPI;
import io.jenkins.docker.connector.DockerComputerAttachConnector;
import io.jenkins.docker.connector.DockerComputerConnector;
import io.jenkins.docker.connector.DockerComputerJNLPConnector;
import io.jenkins.docker.connector.DockerComputerSSHConnector;
import java.io.Serializable;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import org.jenkinsci.plugins.docker.commons.credentials.DockerServerEndpoint;
import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class DockerNodeStepExecutionTest {

    @Test
    void missingDockerCloudFailsPipeline(JenkinsRule rule) throws Exception {
        WorkflowJob job = rule.createProject(WorkflowJob.class, "missing-cloud");
        job.setDefinition(new CpsFlowDefinition("dockerNode('jenkins/agent') { echo 'Agent started' }", true));
        QueueTaskFuture<WorkflowRun> build = job.scheduleBuild2(0);
        try {
            WorkflowRun run = build.get(20, TimeUnit.SECONDS);
            rule.assertBuildStatus(Result.FAILURE, run);
            rule.assertLogContains(
                    "Must either specify dockerHost/credentialsId, or define at least one Docker cloud", run);
            rule.assertLogNotContains("Agent started", run);
        } finally {
            build.cancel(true);
        }
    }

    @Test
    void unconfiguredDockerCloudUriFailsCleanlyWithoutNpe(JenkinsRule rule) throws Exception {
        rule.jenkins.clouds.add(new DockerCloud(
                "empty-uri", new DockerAPI(new DockerServerEndpoint("", null)), Collections.emptyList()));

        WorkflowJob job = rule.createProject(WorkflowJob.class, "empty-cloud-uri");
        job.setDefinition(new CpsFlowDefinition("dockerNode('jenkins/agent') { echo 'Agent started' }", true));
        QueueTaskFuture<WorkflowRun> build = job.scheduleBuild2(0);
        try {
            WorkflowRun run = build.get(20, TimeUnit.SECONDS);
            rule.assertBuildStatus(Result.FAILURE, run);
            rule.assertLogContains(
                    "Must either specify dockerHost/credentialsId, or define at least one Docker cloud", run);
            rule.assertLogNotContains("NullPointerException", run);
            rule.assertLogNotContains("Agent started", run);
        } finally {
            build.cancel(true);
        }
    }

    @Test
    void credentialsIdWithoutDockerHostFallsBackToConfiguredCloudUri(JenkinsRule rule) throws Exception {
        // An unconfigured cloud without URI precedes a valid TLS TCP cloud.
        rule.jenkins.clouds.add(new DockerCloud(
                "empty-uri", new DockerAPI(new DockerServerEndpoint(null, null)), Collections.emptyList()));
        rule.jenkins.clouds.add(new DockerCloud(
                "tcp-cloud",
                new DockerAPI(new DockerServerEndpoint("tcp://127.0.0.1:2376", null)),
                Collections.emptyList()));

        WorkflowJob job = rule.createProject(WorkflowJob.class, "creds-without-host");
        job.setDefinition(new CpsFlowDefinition(
                "dockerNode(image: 'jenkins/agent', credentialsId: 'missing-cred-id') { echo 'Agent started' }", true));
        QueueTaskFuture<WorkflowRun> build = job.scheduleBuild2(0);
        try {
            WorkflowRun run = build.get(20, TimeUnit.SECONDS);
            rule.assertBuildStatus(Result.FAILURE, run);
            // Proof that the cloud's tcp:// URI was resolved instead of leaving uri == null and throwing NPE:
            rule.assertLogContains("missing-cred-id", run);
            rule.assertLogNotContains("NullPointerException", run);
            rule.assertLogNotContains("Agent started", run);
        } finally {
            build.cancel(true);
        }
    }

    @Test
    void credentialsIdWithoutDockerHostAndWithoutCloudFailsCleanlyWithoutNpe(JenkinsRule rule) throws Exception {
        WorkflowJob job = rule.createProject(WorkflowJob.class, "creds-without-cloud");
        job.setDefinition(new CpsFlowDefinition(
                "dockerNode(image: 'jenkins/agent', credentialsId: 'some-cred') { echo 'Agent started' }", true));
        QueueTaskFuture<WorkflowRun> build = job.scheduleBuild2(0);
        try {
            WorkflowRun run = build.get(20, TimeUnit.SECONDS);
            rule.assertBuildStatus(Result.FAILURE, run);
            rule.assertLogNotContains("NullPointerException", run);
            rule.assertLogNotContains("Agent started", run);
        } finally {
            build.cancel(true);
        }
    }

    @Test
    void testIsSerializableDockerComputerConnector() throws Exception {
        // Given
        final Serializable serialisable = new Serializable() {
            @Override
            public String toString() {
                return "serialisableButNotConnector";
            }
        };
        final Object neither = new String("neither");
        final DockerComputerConnector attach = new DockerComputerAttachConnector() {
            @Override
            public String toString() {
                return "attach";
            }
        };
        final DockerComputerConnector jnlp = new DockerComputerJNLPConnector() {
            @Override
            public String toString() {
                return "jnlpNotSerializable";
            }
        };
        final DockerComputerConnector ssh = new DockerComputerSSHConnector(null) {
            @Override
            public String toString() {
                return "sshNotSerializable";
            }
        };
        final Object[] unusables = {serialisable, neither, jnlp, ssh};

        // When
        final String attachReason = DockerNodeStepExecution.getReasonWhyThisIsNotASerializableDockerComputerConnector(
                attach.toString(), attach.getClass());
        final String serialisableReason =
                DockerNodeStepExecution.getReasonWhyThisIsNotASerializableDockerComputerConnector(
                        serialisable.toString(), serialisable.getClass());
        final String neitherReason = DockerNodeStepExecution.getReasonWhyThisIsNotASerializableDockerComputerConnector(
                neither.toString(), neither.getClass());
        final String jnlpReason = DockerNodeStepExecution.getReasonWhyThisIsNotASerializableDockerComputerConnector(
                jnlp.toString(), jnlp.getClass());
        final String sshReason = DockerNodeStepExecution.getReasonWhyThisIsNotASerializableDockerComputerConnector(
                ssh.toString(), ssh.getClass());

        // Then
        assertNull(attachReason);
        assertNotNull(serialisableReason);
        assertNotNull(neitherReason);
        assertNotNull(jnlpReason);
        assertNotNull(sshReason);
        DockerNodeStepExecution.assertIsSerializableDockerComputerConnector(attach);
        for (final Object unusable : unusables) {
            final String what = unusable.toString();
            try {
                DockerNodeStepExecution.assertIsSerializableDockerComputerConnector(unusable);
            } catch (IllegalArgumentException ex) {
                final String actualMsg = ex.getMessage();
                assertThat(actualMsg, containsString(what));
            }
        }
    }
}
