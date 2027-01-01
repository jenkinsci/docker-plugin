package io.jenkins.docker.connector;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.cloudbees.plugins.credentials.SystemCredentialsProvider;
import com.cloudbees.plugins.credentials.common.StandardUsernameCredentials;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.dockerjava.api.command.CreateContainerCmd;
import com.github.dockerjava.api.command.InspectContainerResponse;
import com.github.dockerjava.api.model.AuthConfig;
import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.api.model.PortBinding;
import com.github.dockerjava.api.model.Ports;
import com.github.dockerjava.core.command.CreateContainerCmdImpl;
import com.nirima.jenkins.plugins.docker.DockerTemplate;
import com.nirima.jenkins.plugins.docker.DockerTemplateBase;
import com.trilead.ssh2.signature.RSAKeyAlgorithm;
import hudson.Functions;
import hudson.plugins.sshslaves.verifiers.NonVerifyingKeyVerificationStrategy;
import io.jenkins.docker.client.DockerAPI;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Base64;
import java.util.Map;
import jenkins.bouncycastle.api.PEMEncodable;
import org.jenkinsci.main.modules.instance_identity.InstanceIdentity;
import org.jenkinsci.plugins.docker.commons.credentials.DockerServerEndpoint;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.jvnet.hudson.test.Issue;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;
import org.mockito.Mockito;
import org.testcontainers.DockerClientFactory;

@WithJenkins
class DockerComputerSSHConnectorTest extends DockerComputerConnectorTest {

    private static final String SSH_AGENT_IMAGE_IMAGENAME = "jenkins/ssh-agent";
    /**
     * Where the JDK can be found.
     * <p>
     * <b>MAINTENANCE NOTE:</b> Originally, Java was on the PATH and the SSH
     * connector found it there. Then, the image changed and java wasn't on the path
     * anymore and had to be set in the unit-tests to
     * <code>"/usr/local/openjdk-8/bin/java"</code>. Then, the image changed again
     * and java was on the path again but had moved.
     * </p>
     * TL;DR: If java is on the path then this can (and should) be null, but if it
     * isn't on the path then we'll need to set this to where java has been moved
     * to.
     */
    private static final String SSH_AGENT_IMAGE_JAVAPATH = null;

    protected static String getJenkinsDockerImageVersionForThisEnvironment() {
        /*
         * Maintenance note: This code needs to follow the tagging strategy used in
         * https://hub.docker.com/r/jenkins/ssh-agent/tags etc.
         */
        // TODO Switch to "latest" after adapting to https://github.com/jenkinsci/docker-ssh-agent/issues/513
        String label = "6.11.1";
        if (Functions.isWindows()) {
            label = label + "-nanoserver-ltsc2019";
        }
        return getJavaVersion() >= 21 ? label + "-jdk21" : label + "-jdk17";
    }

    @Test
    void connectAgentViaSSHUsingInjectSshKey() throws Exception {
        assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        final DockerComputerSSHConnector.SSHKeyStrategy sshKeyStrategy =
                new DockerComputerSSHConnector.InjectSSHKey(COMMON_IMAGE_USERNAME);
        final DockerComputerSSHConnector connector = new DockerComputerSSHConnector(sshKeyStrategy);
        connector.setJavaPath(SSH_AGENT_IMAGE_JAVAPATH);
        final String imagenameAndVersion =
                SSH_AGENT_IMAGE_IMAGENAME + ':' + getJenkinsDockerImageVersionForThisEnvironment();

        final DockerTemplate template = new DockerTemplate(
                new DockerTemplateBase(imagenameAndVersion),
                connector,
                getLabelForTemplate(),
                COMMON_IMAGE_HOMEDIR,
                INSTANCE_CAP);
        template.setName("connectAgentViaSSHUsingInjectSshKey");
        should_connect_agent(template);
    }

    @Test
    void connectAgentViaSSHUsingCredentialsKey() throws Exception {
        assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        final InstanceIdentity id = InstanceIdentity.get();
        final String privateKey = PEMEncodable.create(id.getPrivate()).encode();
        final String publicKey =
                "ssh-rsa " + Base64.getEncoder().encodeToString(new RSAKeyAlgorithm().encodePublicKey(id.getPublic()));
        final String credentialsId = "tempCredId";
        final StandardUsernameCredentials credentials =
                DockerComputerSSHConnector.makeCredentials(credentialsId, COMMON_IMAGE_USERNAME, privateKey);
        SystemCredentialsProvider.getInstance().getCredentials().add(credentials);
        final DockerComputerSSHConnector.SSHKeyStrategy sshKeyStrategy =
                new DockerComputerSSHConnector.ManuallyConfiguredSSHKey(
                        credentialsId, new NonVerifyingKeyVerificationStrategy());
        final DockerComputerSSHConnector connector = new DockerComputerSSHConnector(sshKeyStrategy);
        connector.setJavaPath(SSH_AGENT_IMAGE_JAVAPATH);
        final String imagenameAndVersion =
                SSH_AGENT_IMAGE_IMAGENAME + ':' + getJenkinsDockerImageVersionForThisEnvironment();
        final DockerTemplate template = new DockerTemplate(
                new DockerTemplateBase(imagenameAndVersion),
                connector,
                getLabelForTemplate(),
                COMMON_IMAGE_HOMEDIR,
                INSTANCE_CAP);
        template.getDockerTemplateBase().setEnvironmentsString("JENKINS_AGENT_SSH_PUBKEY=" + publicKey);
        template.setName("connectAgentViaSSHUsingCredentialsKey");
        should_connect_agent(template);
    }

    @Test
    void testPortBinding() throws IOException, InterruptedException {
        // Given
        DockerComputerSSHConnector connector =
                new DockerComputerSSHConnector(Mockito.mock(DockerComputerSSHConnector.SSHKeyStrategy.class));
        CreateContainerCmdImpl cmd = new CreateContainerCmdImpl(
                Mockito.mock(CreateContainerCmd.Exec.class), Mockito.mock(AuthConfig.class), "");
        HostConfig hostConfig = cmd.getHostConfig();
        if (hostConfig == null) {
            hostConfig = new HostConfig();
            cmd.withHostConfig(hostConfig);
        }
        final PortBinding exportContainerPort42 = PortBinding.parse("42:42");
        hostConfig.withPortBindings(exportContainerPort42);
        final ExposedPort port42 = new ExposedPort(42);
        final ExposedPort port22 = new ExposedPort(22);

        // When
        connector.setPort(22);
        connector.beforeContainerCreated(Mockito.mock(DockerAPI.class), "/workdir", cmd);

        // Then
        final Ports actualPortBindings = cmd.getHostConfig().getPortBindings();
        assertNotNull(actualPortBindings);
        final Map<ExposedPort, Ports.Binding[]> actualBindingMap = actualPortBindings.getBindings();
        assertNotNull(actualBindingMap);
        assertEquals(2, actualBindingMap.size());

        final Ports.Binding[] actualBindingsForPort42 = actualBindingMap.get(port42);
        assertNotNull(actualBindingsForPort42);
        assertEquals(1, actualBindingsForPort42.length);
        final String actualHostPortSpecForPort42 = actualBindingsForPort42[0].getHostPortSpec();
        assertEquals("42", actualHostPortSpecForPort42);

        final Ports.Binding[] actualBindingsForPort22 = actualBindingMap.get(port22);
        assertNotNull(actualBindingsForPort22);
        assertEquals(1, actualBindingsForPort22.length);
        final String actualHostPortSpecForPort22 = actualBindingsForPort22[0].getHostPortSpec();
        assertNull(actualHostPortSpecForPort22);
    }

    @Test
    void testPortBindingPort22() throws IOException, InterruptedException {
        // Given
        DockerComputerSSHConnector connector =
                new DockerComputerSSHConnector(Mockito.mock(DockerComputerSSHConnector.SSHKeyStrategy.class));
        CreateContainerCmdImpl cmd = new CreateContainerCmdImpl(
                Mockito.mock(CreateContainerCmd.Exec.class), Mockito.mock(AuthConfig.class), "");
        HostConfig hostConfig = cmd.getHostConfig();
        if (hostConfig == null) {
            hostConfig = new HostConfig();
            cmd.withHostConfig(hostConfig);
        }
        final PortBinding exportContainerPort42 = PortBinding.parse("42:42");
        final PortBinding exportContainerPort22 = PortBinding.parse("3022:22");
        hostConfig.withPortBindings(exportContainerPort42, exportContainerPort22);
        final ExposedPort port42 = new ExposedPort(42);
        final ExposedPort port22 = new ExposedPort(22);

        // When
        connector.setPort(22);
        connector.beforeContainerCreated(Mockito.mock(DockerAPI.class), "/workdir", cmd);

        // Then
        final Ports actualPortBindings = cmd.getHostConfig().getPortBindings();
        assertNotNull(actualPortBindings);
        final Map<ExposedPort, Ports.Binding[]> actualBindingMap = actualPortBindings.getBindings();
        assertNotNull(actualBindingMap);
        assertEquals(2, actualBindingMap.size());

        final Ports.Binding[] actualBindingsForPort42 = actualBindingMap.get(port42);
        assertNotNull(actualBindingsForPort42);
        assertEquals(1, actualBindingsForPort42.length);
        final String actualHostPortSpecForPort42 = actualBindingsForPort42[0].getHostPortSpec();
        assertEquals("42", actualHostPortSpecForPort42);

        final Ports.Binding[] actualBindingsForPort22 = actualBindingMap.get(port22);
        assertNotNull(actualBindingsForPort22);
        assertEquals(1, actualBindingsForPort22.length);
        final String actualHostPortSpecForPort22 = actualBindingsForPort22[0].getHostPortSpec();
        assertEquals("3022", actualHostPortSpecForPort22);
    }

    @Test
    void addressUsesThePublishedPort() throws IOException {
        final InspectContainerResponse container =
                inspectContainer("bridge", "{\"22/tcp\": [{\"HostIp\": \"0.0.0.0\", \"HostPort\": \"32770\"}]}");

        final InetSocketAddress address = DockerComputerSSHConnector.getBindingForPort(dockerApi(), container, 22);

        assertEquals("docker.example.com", address.getHostString());
        assertEquals(32770, address.getPort());
    }

    @Test
    void addressUsesTheContainerPortWithHostNetworking() throws IOException {
        // Docker doesn't publish any ports for a container that uses the network of its host
        final InspectContainerResponse container = inspectContainer("host", "{}");

        final InetSocketAddress address = DockerComputerSSHConnector.getBindingForPort(dockerApi(), container, 2222);

        assertEquals("docker.example.com", address.getHostString());
        assertEquals(2222, address.getPort());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"22/tcp\": null}", "null"})
    @Issue("https://github.com/jenkinsci/docker-plugin/issues/1156")
    void unpublishedPortIsReported(String ports) throws IOException {
        final InspectContainerResponse container = inspectContainer("agents", ports);

        final IOException e = assertThrows(
                IOException.class, () -> DockerComputerSSHConnector.getBindingForPort(dockerApi(), container, 22));

        assertEquals(
                "Unable to connect to container 3f4e: its SSH port 22/tcp is not published on the Docker host"
                        + " (network mode: agents, container status: running)."
                        + " Check the network and the port bindings of the Docker template.",
                e.getMessage());
    }

    private static DockerAPI dockerApi() {
        final DockerAPI api = Mockito.mock(DockerAPI.class);
        Mockito.when(api.getDockerHost()).thenReturn(new DockerServerEndpoint("tcp://docker.example.com:2376", null));
        return api;
    }

    private static InspectContainerResponse inspectContainer(String networkMode, String ports) throws IOException {
        final String json =
                "{\"Id\": \"3f4e\", \"State\": {\"Status\": \"running\"}, \"HostConfig\": {\"NetworkMode\": \""
                        + networkMode + "\"}, \"NetworkSettings\": {\"Ports\": " + ports + "}}";
        return new ObjectMapper().readValue(json, InspectContainerResponse.class);
    }
}
