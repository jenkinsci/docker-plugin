package com.nirima.jenkins.plugins.docker;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWithIgnoringCase;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.dockerjava.api.command.CreateContainerCmd;
import com.github.dockerjava.api.model.AccessMode;
import com.github.dockerjava.api.model.BindOptions;
import com.github.dockerjava.api.model.BindPropagation;
import com.github.dockerjava.api.model.Capability;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.api.model.Mount;
import com.github.dockerjava.api.model.MountType;
import com.github.dockerjava.api.model.TmpfsOptions;
import com.github.dockerjava.api.model.VolumesFrom;
import com.nirima.jenkins.plugins.docker.utils.JenkinsUtils;
import hudson.util.FormValidation;
import hudson.util.FormValidation.Kind;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.Issue;

class DockerTemplateBaseTest {

    @BeforeAll
    static void setUpClass() {
        JenkinsUtils.setTestInstanceId(DockerTemplateBaseTest.class.getSimpleName());
    }

    @AfterAll
    static void tearDownClass() {
        JenkinsUtils.setTestInstanceId(null);
    }

    @Test
    void fillContainerConfigWithInitEnabled() {
        final CreateContainerCmd cmd = mock(CreateContainerCmd.class);
        final HostConfig hostConfig = mock(HostConfig.class);
        when(cmd.getHostConfig()).thenReturn(hostConfig);
        final DockerTemplateBase template = new DockerTemplateBase("test-image");
        template.setInit(true);
        template.fillContainerConfig(cmd);
        verify(hostConfig).withInit(true);
    }

    @Test
    void fillContainerConfigLeavesInitUnsetByDefault() {
        final CreateContainerCmd cmd = mock(CreateContainerCmd.class);
        final HostConfig hostConfig = mock(HostConfig.class);
        when(cmd.getHostConfig()).thenReturn(hostConfig);
        final DockerTemplateBase template = new DockerTemplateBase("test-image");
        template.fillContainerConfig(cmd);
        verify(hostConfig, never()).withInit(any());
    }

    // https://github.com/jenkinsci/docker-plugin/pull/643
    @Test
    void fillContainerConfigGivenShmSizeThenSetsShmSize() {
        // null/empty/negative values result in no value being set, so the
        // defaults are used
        testFillContainerShmSize("null", null, false, null);
        testFillContainerShmSize("negative", -1234, false, null);
        testFillContainerShmSize("zero", 0, false, null);
        // 1 means 1 megabyte = 1048576 bytes
        testFillContainerShmSize("one", 1, true, 1048576L);
        // value could be as high as Integer.MAX_VALUE, so ensure we cope
        // 2147483647 means 2147483647 megabytes = 2251799812636672 bytes
        testFillContainerShmSize("max", 2147483647, true, 2251799812636672L);
    }

    private static void testFillContainerShmSize(
            final String imageName,
            final Integer shmSizeToSet,
            final boolean shmSizeIsExpectedToBeSet,
            final Long expectedShmSizeSet) {
        // Given
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase(imageName);
        instanceUnderTest.setShmSize(shmSizeToSet);

        // When
        instanceUnderTest.fillContainerConfig(mockCmd);

        // Then
        if (shmSizeIsExpectedToBeSet) {
            verify(mockHostConfig, times(1)).withShmSize(expectedShmSizeSet);
        } else {
            verify(mockHostConfig, never()).withShmSize(anyLong());
        }
    }

    // https://github.com/jenkinsci/docker-plugin/issues/642
    @Test
    void fillContainerConfigGivenEnvironmentThenSetsEnvs() {
        // null/empty values result in no value being set
        testFillContainerEnvironmentVariable("null", null, false);
        testFillContainerEnvironmentVariable("empty", "", false);
        // anything else, we should set things
        testFillContainerEnvironmentVariable("oneVar", "HOST_HOSTNAME=luu182d", true, "HOST_HOSTNAME=luu182d");
        testFillContainerEnvironmentVariable("multiple", "foo=bar\na=b\n\n", true, "foo=bar", "a=b");
    }

    private static void testFillContainerEnvironmentVariable(
            final String imageName,
            final String environmentStringToSet,
            final boolean envsIsExpectedToBeSet,
            final String... expectedEnvsSet) {
        // Given
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase(imageName);
        instanceUnderTest.setEnvironmentsString(environmentStringToSet);

        // When
        instanceUnderTest.fillContainerConfig(mockCmd);

        // Then
        if (envsIsExpectedToBeSet) {
            verify(mockCmd, times(1)).withEnv(expectedEnvsSet);
            verify(mockCmd, never()).withEnv(anyList());
        } else {
            verify(mockCmd, never()).withEnv((String[]) any());
            verify(mockCmd, never()).withEnv(anyList());
        }
    }

    @Test
    void fillContainerConfigGivenExtraGroupsThenSetsGroupAdd() {
        // null/empty values result in no value being set
        testFillContainerGroupAdd("null", null, false);
        testFillContainerGroupAdd("empty", "", false);
        testFillContainerGroupAdd("spaces", "\n\n", false);

        // anything else, we should set things
        testFillContainerGroupAdd("one", "foo", true, "foo");
        testFillContainerGroupAdd("two", "foo\nbar", true, "foo", "bar");
        testFillContainerGroupAdd("twospaced", "\nfoo\n\nbar\n\n", true, "foo", "bar");
    }

    private static void testFillContainerGroupAdd(
            String imageName,
            String extraGroupsStringToSet,
            boolean groupAddIsExpectedToBeSet,
            String... expectedGroupsSet) {
        // Given
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase(imageName);
        instanceUnderTest.setExtraGroupsString(extraGroupsStringToSet);

        // When
        instanceUnderTest.fillContainerConfig(mockCmd);

        // Then
        if (groupAddIsExpectedToBeSet) {
            verify(mockHostConfig, times(1)).withGroupAdd(List.of(expectedGroupsSet));
        } else {
            verify(mockHostConfig, never()).withGroupAdd(anyList());
        }
    }

    @Test
    void fillContainerConfigGivenSecurityOptions() {
        testFillContainerSecurityOpts("null", null, false, null);
        String seccompSecurityOptUnconfined = "seccomp=unconfined";
        testFillContainerSecurityOpts(
                "unconfined", List.of(seccompSecurityOptUnconfined), true, List.of(seccompSecurityOptUnconfined));
    }

    private static void testFillContainerSecurityOpts(
            final String imageName,
            final List<String> securityOptsToSet,
            final boolean securityOptsIsExpectedToBeSet,
            final List<String> expectedSecurityOpts) {
        // Given
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase(imageName);
        instanceUnderTest.setSecurityOpts(securityOptsToSet);

        // When
        instanceUnderTest.fillContainerConfig(mockCmd);

        // Then
        if (securityOptsIsExpectedToBeSet) {
            verify(mockHostConfig, times(1)).withSecurityOpts(expectedSecurityOpts);
        } else {
            verify(mockHostConfig, never()).withSecurityOpts(anyList());
        }
    }

    @Test
    void fillContainerConfigGivenCapabilitiesToAdd() {
        testFillContainerCapabilitiesToAdd("null", null, false, null);
        String toAddInString = "AUDIT_CONTROL";
        Capability toAdd = Capability.AUDIT_CONTROL;
        testFillContainerCapabilitiesToAdd("toAdd", List.of(toAddInString), true, new Capability[] {toAdd});
    }

    @Test
    void fillContainerConfigGivenCapabilitiesToAddWithException() {
        assertThrows(
                IllegalArgumentException.class,
                () -> testFillContainerCapabilitiesToAdd("not existing", List.of("DUMMY"), false, null));
    }

    private static void testFillContainerCapabilitiesToAdd(
            final String imageName,
            final List<String> capabilitiesToSet,
            final boolean capabilitiesIsExpectedToBeSet,
            final Capability[] expectedCapabilities) {
        // Given
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase(imageName);
        instanceUnderTest.setCapabilitiesToAdd(capabilitiesToSet);

        // When
        instanceUnderTest.fillContainerConfig(mockCmd);

        // Then
        if (capabilitiesIsExpectedToBeSet) {
            verify(mockHostConfig, times(1)).withCapAdd(expectedCapabilities);
        } else {
            verify(mockHostConfig, never()).withCapAdd(any());
        }
    }

    @Test
    void fillContainerConfigGivenCapabilitiesToDrop() {
        testFillContainerCapabilitiesToDrop("null", null, false, null);
        String toDropInString = "AUDIT_CONTROL";
        Capability toDrop = Capability.AUDIT_CONTROL;
        testFillContainerCapabilitiesToDrop("toDrop", List.of(toDropInString), true, new Capability[] {toDrop});
    }

    @Test
    void fillContainerConfigGivenCapabilitiesToDropWithException() {
        assertThrows(
                IllegalArgumentException.class,
                () -> testFillContainerCapabilitiesToDrop("not existing", List.of("DUMMY"), false, null));
    }

    private static void testFillContainerCapabilitiesToDrop(
            final String imageName,
            final List<String> capabilitiesToSet,
            final boolean capabilitiesIsExpectedToBeSet,
            final Capability[] expectedCapabilities) {
        // Given
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase(imageName);
        instanceUnderTest.setCapabilitiesToDrop(capabilitiesToSet);

        // When
        instanceUnderTest.fillContainerConfig(mockCmd);

        // Then
        if (capabilitiesIsExpectedToBeSet) {
            verify(mockHostConfig, times(1)).withCapDrop(expectedCapabilities);
        } else {
            verify(mockHostConfig, never()).withCapDrop(any());
        }
    }

    @Test
    void fillContainerConfigCgroupParent() {
        testFillContainerConfigCgroupParent("not existing", "dummy_cgroup_parent", true);
    }

    @Test
    void fillContainerConfigNoCgroupParent() {
        testFillContainerConfigCgroupParent("not existing", "", false);
    }

    private static void testFillContainerConfigCgroupParent(
            final String imageName, final String cgroupParent, final boolean wasSet) {
        // Given
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase(imageName);
        instanceUnderTest.setCgroupParent(cgroupParent);

        // When
        instanceUnderTest.fillContainerConfig(mockCmd);

        // Then
        if (wasSet) {
            verify(mockHostConfig, times(1)).withCgroupParent(cgroupParent);
        } else {
            verify(mockHostConfig, never()).withCgroupParent(cgroupParent);
        }
    }

    @Test
    void fillContainerConfigCpus() {
        testFillContainerConfigCpus("not existing", "1.5", 1500000000L);
    }

    @Test
    void fillContainerConfigCpusNotSet() {
        testFillContainerConfigCpus("not existing", "", 0L);
    }

    private static void testFillContainerConfigCpus(final String imageName, final String cpus, final Long result) {
        // Given
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase(imageName);
        instanceUnderTest.setCpus(cpus);

        // When
        instanceUnderTest.fillContainerConfig(mockCmd);

        // Then
        if (cpus.isEmpty()) {
            verify(mockHostConfig, never()).withNanoCPUs(result);
        } else {
            verify(mockHostConfig, times(1)).withNanoCPUs(result);
        }
    }

    @Test
    void validateContainerConfigCpusString() {
        testValidateContainerConfigCpusString("", FormValidation.Kind.OK);
        testValidateContainerConfigCpusString("10.3", FormValidation.Kind.OK);
        testValidateContainerConfigCpusString("asd10.3", FormValidation.Kind.ERROR);
        testValidateContainerConfigCpusString("-10.3", FormValidation.Kind.ERROR);
        testValidateContainerConfigCpusString("1", FormValidation.Kind.OK);
        testValidateContainerConfigCpusString(".1", FormValidation.Kind.ERROR);
        testValidateContainerConfigCpusString("23.5a", FormValidation.Kind.ERROR);
        testValidateContainerConfigCpusString("23.", FormValidation.Kind.ERROR);
    }

    private static void testValidateContainerConfigCpusString(final String cpus, final FormValidation.Kind result) {
        // Given
        final DockerTemplateBase.DescriptorImpl desc = new DockerTemplateBase.DescriptorImpl();

        // When
        FormValidation doCheckCpus = desc.doCheckCpus(cpus);

        // Then
        assertThat("Check cpus string: '" + cpus + "'", doCheckCpus.kind == result);
    }

    @Test
    void doNotOverrideDigestsWhenCalculatingFullName() {
        String simpleBaseImage = "jenkins/inbound-agent";
        String imageWithRegistry = "registry.example.org/" + simpleBaseImage;
        String tag = ":4.3-9-jdk8-nanoserver-1809";
        String digest = "@sha256:3e64707b1244724e6d958f8aea840cc307fc2777c0bff4b236757f636a83da46";

        assertThat(
                "fall back to latest tag if none given",
                new DockerTemplateBase(simpleBaseImage).getFullImageId(),
                endsWithIgnoringCase(":latest"));

        assertThat(
                "handle missing tag but existing colon",
                new DockerTemplateBase(simpleBaseImage + ":").getFullImageId(),
                endsWithIgnoringCase(":latest"));

        assertThat(
                "do not fix missing sha256 checksum with a tag",
                new DockerTemplateBase(simpleBaseImage + "@sha256:").getFullImageId(),
                not(endsWithIgnoringCase("latest")));

        assertThat(
                "fall back to latest tag if none given",
                new DockerTemplateBase(imageWithRegistry).getFullImageId(),
                endsWithIgnoringCase(":latest"));

        assertThat(
                "preserve provided tags",
                new DockerTemplateBase(simpleBaseImage + tag).getFullImageId(),
                endsWithIgnoringCase(tag));

        assertThat(
                "preserve provided tags",
                new DockerTemplateBase(imageWithRegistry + tag).getFullImageId(),
                endsWithIgnoringCase(tag));

        assertThat(
                "preserve provided digest",
                new DockerTemplateBase(simpleBaseImage + digest).getFullImageId(),
                endsWithIgnoringCase(digest));

        assertThat(
                "preserve provided digest",
                new DockerTemplateBase(imageWithRegistry + digest).getFullImageId(),
                endsWithIgnoringCase(digest));
    }

    @Test
    void fillContainerConfigGivenVolumes() {
        testFillContainerVolume(
                "randomVolume",
                "/some/path",
                new Mount().withType(MountType.VOLUME).withTarget("/some/path"));

        testFillContainerVolume(
                "namedVolume",
                "aVolume:/aTarget",
                new Mount().withType(MountType.VOLUME).withSource("aVolume").withTarget("/aTarget"));
        testFillContainerVolume(
                "file",
                "aVolume:aFile",
                new Mount().withType(MountType.VOLUME).withSource("aVolume").withTarget("aFile"));
        testFillContainerVolume(
                "readOnlyFile",
                "aVolume:aFile:ro",
                new Mount()
                        .withType(MountType.VOLUME)
                        .withSource("aVolume")
                        .withTarget("aFile")
                        .withReadOnly(true));

        testFillContainerVolume(
                "bind",
                "/aSource:/aTarget",
                new Mount().withType(MountType.BIND).withSource("/aSource").withTarget("/aTarget"));
        testFillContainerVolume(
                "readOnlyBind",
                "/aSource:/aTarget:ro",
                new Mount()
                        .withType(MountType.BIND)
                        .withSource("/aSource")
                        .withTarget("/aTarget")
                        .withReadOnly(true));
        testFillContainerVolume(
                "bindWithPropagation",
                "/aSource:/aTarget:slave",
                new Mount()
                        .withType(MountType.BIND)
                        .withSource("/aSource")
                        .withTarget("/aTarget")
                        .withBindOptions(new BindOptions().withPropagation(BindPropagation.SLAVE)));
    }

    private static void testFillContainerVolume(
            String imageName, String volumeStringToSet, Mount... expectedMountsSet) {
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase(imageName);
        instanceUnderTest.volumes = new String[] {volumeStringToSet};

        instanceUnderTest.readResolve();
        instanceUnderTest.fillContainerConfig(mockCmd);

        verify(mockHostConfig).withMounts(List.of(expectedMountsSet));
    }

    @Test
    void fillContainerConfigGivenMounts() {
        testFillContainerMount(
                "randomVolume",
                "dst=/some/path",
                new Mount().withType(MountType.VOLUME).withTarget("/some/path"));

        testFillContainerMount(
                "namedVolume",
                "source=aVolume,target=/aTarget",
                new Mount().withType(MountType.VOLUME).withSource("aVolume").withTarget("/aTarget"));
        testFillContainerMount(
                "file",
                "type=volume,source=aVolume,destination=aFile",
                new Mount().withType(MountType.VOLUME).withSource("aVolume").withTarget("aFile"));
        testFillContainerMount(
                "roFile",
                "source=aVolume,destination=aFile,ro",
                new Mount()
                        .withType(MountType.VOLUME)
                        .withSource("aVolume")
                        .withTarget("aFile")
                        .withReadOnly(true));
        testFillContainerMount(
                "readOnlyFile",
                "source=aVolume,destination=aFile,readonly",
                new Mount()
                        .withType(MountType.VOLUME)
                        .withSource("aVolume")
                        .withTarget("aFile")
                        .withReadOnly(true));

        testFillContainerMount(
                "bind",
                "type=bind,source=/aSource,target=/aTarget",
                new Mount().withType(MountType.BIND).withSource("/aSource").withTarget("/aTarget"));
        testFillContainerMount(
                "roBind",
                "type=bind,source=/aSource,target=/aTarget,ro",
                new Mount()
                        .withType(MountType.BIND)
                        .withSource("/aSource")
                        .withTarget("/aTarget")
                        .withReadOnly(true));
        testFillContainerMount(
                "readOnlyBind",
                "type=bind,source=/aSource,target=/aTarget,readonly",
                new Mount()
                        .withType(MountType.BIND)
                        .withSource("/aSource")
                        .withTarget("/aTarget")
                        .withReadOnly(true));
        testFillContainerMount(
                "roTrueBind",
                "type=bind,source=/aSource,target=/aTarget,ro=true",
                new Mount()
                        .withType(MountType.BIND)
                        .withSource("/aSource")
                        .withTarget("/aTarget")
                        .withReadOnly(true));
        testFillContainerMount(
                "readOnlyTrueBind",
                "type=bind,source=/aSource,target=/aTarget,readonly=true",
                new Mount()
                        .withType(MountType.BIND)
                        .withSource("/aSource")
                        .withTarget("/aTarget")
                        .withReadOnly(true));
        testFillContainerMount(
                "roOneBind",
                "type=bind,source=/aSource,target=/aTarget,ro=1",
                new Mount()
                        .withType(MountType.BIND)
                        .withSource("/aSource")
                        .withTarget("/aTarget")
                        .withReadOnly(true));
        testFillContainerMount(
                "readOnlyOneBind",
                "type=bind,source=/aSource,target=/aTarget,readonly=1",
                new Mount()
                        .withType(MountType.BIND)
                        .withSource("/aSource")
                        .withTarget("/aTarget")
                        .withReadOnly(true));
        testFillContainerMount(
                "roFalseBind",
                "type=bind,source=/aSource,target=/aTarget,ro=false",
                new Mount()
                        .withType(MountType.BIND)
                        .withSource("/aSource")
                        .withTarget("/aTarget")
                        .withReadOnly(false));
        testFillContainerMount(
                "readOnlyFalseBind",
                "type=bind,source=/aSource,target=/aTarget,readonly=false",
                new Mount()
                        .withType(MountType.BIND)
                        .withSource("/aSource")
                        .withTarget("/aTarget")
                        .withReadOnly(false));
        testFillContainerMount(
                "roZeroBind",
                "type=bind,source=/aSource,target=/aTarget,ro=0",
                new Mount()
                        .withType(MountType.BIND)
                        .withSource("/aSource")
                        .withTarget("/aTarget")
                        .withReadOnly(false));
        testFillContainerMount(
                "readOnlyZeroBind",
                "type=bind,source=/aSource,target=/aTarget,readonly=0",
                new Mount()
                        .withType(MountType.BIND)
                        .withSource("/aSource")
                        .withTarget("/aTarget")
                        .withReadOnly(false));
        testFillContainerMount(
                "bindWithPropagation",
                "type=bind,source=/aSource,target=/aTarget,bind-propagation=rslave",
                new Mount()
                        .withType(MountType.BIND)
                        .withSource("/aSource")
                        .withTarget("/aTarget")
                        .withBindOptions(new BindOptions().withPropagation(BindPropagation.R_SLAVE)));

        testFillContainerMount(
                "tmpfs",
                "type=tmpfs,destination=/aTarget",
                new Mount().withType(MountType.TMPFS).withTarget("/aTarget"));
        testFillContainerMount(
                "tmpfsWithOption",
                "type=tmpfs,destination=/aTarget,tmpfs-mode=0700",
                new Mount()
                        .withType(MountType.TMPFS)
                        .withTarget("/aTarget")
                        .withTmpfsOptions(new TmpfsOptions().withMode(448)));

        testFillContainerMount(
                "tmpfsNoexecDisabled",
                "type=tmpfs,destination=/aTarget,tmpfs-noexec=false",
                new Mount().withType(MountType.TMPFS).withTarget("/aTarget"));

        testFillContainerMount(
                "npipe",
                "type=npipe,source=\\\\.\\pipe\\docker_engine,destination=\\\\.\\pipe\\docker_engine",
                new Mount()
                        .withType(MountType.NPIPE)
                        .withSource("\\\\.\\pipe\\docker_engine")
                        .withTarget("\\\\.\\pipe\\docker_engine"));
    }

    private static void testFillContainerMount(String imageName, String mountStringToSet, Mount... expectedMountsSet) {
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase(imageName);
        instanceUnderTest.setMountsString(mountStringToSet);

        instanceUnderTest.fillContainerConfig(mockCmd);

        verify(mockHostConfig).withMounts(List.of(expectedMountsSet));
    }

    @Test
    void fillContainerConfigGivenReadOnlyRootfs() {
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase("readOnlyRootfs");
        instanceUnderTest.setReadOnlyRootfs(true);

        instanceUnderTest.fillContainerConfig(mockCmd);

        verify(mockHostConfig).withReadonlyRootfs(true);
    }

    @Test
    void fillContainerConfigDefaultsToWritableRootfs() {
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase("writableRootfs");

        assertThat(instanceUnderTest.isReadOnlyRootfs(), is(false));
        instanceUnderTest.fillContainerConfig(mockCmd);

        verify(mockHostConfig).withReadonlyRootfs(false);
    }

    @Test
    void readOnlyRootfsIsPartOfEqualsHashCodeAndToString() {
        final DockerTemplateBase writable = new DockerTemplateBase("image");
        final DockerTemplateBase readOnly = new DockerTemplateBase("image");
        readOnly.setReadOnlyRootfs(true);

        assertThat(readOnly, not(writable));
        assertThat(readOnly.hashCode(), not(writable.hashCode()));
        assertThat(readOnly.toString(), containsString("readOnlyRootfs=true"));

        writable.setReadOnlyRootfs(true);
        assertThat(readOnly, is(writable));
        assertThat(readOnly.hashCode(), is(writable.hashCode()));
    }

    @Test
    void fillContainerConfigGivenTmpfsNoexec() {
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase("tmpfsNoexec");
        instanceUnderTest.setMountsString(
                "type=tmpfs,destination=/tmp,tmpfs-noexec=true,tmpfs-size=67108864,tmpfs-mode=1777,readonly=true");

        instanceUnderTest.fillContainerConfig(mockCmd);

        verify(mockHostConfig).withTmpFs(Map.of("/tmp", "ro,noexec,size=67108864,mode=1777"));
        verify(mockHostConfig, never()).withMounts(anyList());
    }

    @Test
    void fillContainerConfigGivenTmpfsNoexecAndRegularMount() {
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase("mixedMounts");
        instanceUnderTest.setMountsString(
                "type=tmpfs,destination=/tmp,tmpfs-noexec=true\ntype=volume,source=cache,target=/cache");

        instanceUnderTest.fillContainerConfig(mockCmd);

        verify(mockHostConfig).withTmpFs(Map.of("/tmp", "noexec"));
        verify(mockHostConfig)
                .withMounts(List.of(new Mount()
                        .withType(MountType.VOLUME)
                        .withSource("cache")
                        .withTarget("/cache")));
    }

    @Test
    void fillContainerConfigGivenTmpfsNoexecWithZeroSizeAndMode() {
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase("tmpfsNoexecDefaults");
        instanceUnderTest.setMountsString("type=tmpfs,destination=/tmp,tmpfs-noexec=true,tmpfs-size=0,tmpfs-mode=0000");

        instanceUnderTest.fillContainerConfig(mockCmd);

        verify(mockHostConfig).withTmpFs(Map.of("/tmp", "noexec"));
        verify(mockHostConfig, never()).withMounts(anyList());
    }

    @Test
    void rejectDuplicateMountDestinationWhenTmpfsNoexecIsEnabled() {
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase("duplicateTmpfsNoexec");
        instanceUnderTest.setMountsString("type=tmpfs,destination=/tmp,tmpfs-noexec=true,readonly=true\n"
                + "type=tmpfs,destination=/tmp,tmpfs-noexec=true");

        assertThrows(IllegalArgumentException.class, () -> instanceUnderTest.fillContainerConfig(mockCmd));
    }

    @Test
    void rejectDuplicateDestinationWhenTmpfsNoexecFollowsRegularMount() {
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase("duplicateRegularBeforeTmpfsNoexec");
        instanceUnderTest.setMountsString(
                "type=volume,source=cache,target=/tmp\ntype=tmpfs,destination=/tmp,tmpfs-noexec=true");

        assertThrows(IllegalArgumentException.class, () -> instanceUnderTest.fillContainerConfig(mockCmd));
    }

    @Test
    void rejectDuplicateDestinationWhenRegularMountFollowsTmpfsNoexec() {
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase("duplicateTmpfsNoexecBeforeRegular");
        instanceUnderTest.setMountsString(
                "type=tmpfs,destination=/tmp,tmpfs-noexec=true\ntype=volume,source=cache,target=/tmp");

        assertThrows(IllegalArgumentException.class, () -> instanceUnderTest.fillContainerConfig(mockCmd));
    }

    @Test
    void validateTmpfsNoexecMountOption() {
        final DockerTemplateBase.DescriptorImpl descriptor = new DockerTemplateBase.DescriptorImpl();

        assertThat(
                descriptor.doCheckMountsString("type=tmpfs,destination=/tmp,tmpfs-noexec=true", null).kind,
                is(FormValidation.Kind.OK));
        assertThat(
                descriptor.doCheckMountsString("type=bind,destination=/tmp,tmpfs-noexec=true", null).kind,
                is(FormValidation.Kind.ERROR));
        assertThat(
                descriptor.doCheckMountsString("type=tmpfs,destination=/tmp,tmpfs-noexec=maybe", null).kind,
                is(FormValidation.Kind.ERROR));
    }

    @Issue("JENKINS-53666")
    @Test
    void validateMountsSharingRemoteFs() {
        final DockerTemplateBase.DescriptorImpl descriptor = new DockerTemplateBase.DescriptorImpl();

        // the configuration from the issue: the remote FS root is bind mounted from the host
        assertMountCheck(
                descriptor, "type=bind,source=/home/jenkins,target=/home/jenkins", "/home/jenkins", Kind.WARNING);
        assertMountCheck(descriptor, "type=volume,source=agents,target=/home", "/home/jenkins/", Kind.WARNING);
        assertMountCheck(
                descriptor, "type=bind,src=/srv/ws,dst=/home/jenkins/workspace", "/home/jenkins", Kind.WARNING);
        assertMountCheck(
                descriptor, "type=bind,src=/srv/ws,dst=/home/jenkins/workspace/job", "/home/jenkins", Kind.WARNING);
        assertMountCheck(
                descriptor,
                "type=tmpfs,destination=/tmp\ntype=bind,source=/home/jenkins,target=/home/jenkins",
                "/home/jenkins",
                Kind.WARNING);

        // mounts that do not share the root or the workspace between agents
        assertMountCheck(descriptor, "type=bind,source=/srv/m2,target=/home/jenkins/.m2", "/home/jenkins", Kind.OK);
        assertMountCheck(descriptor, "type=bind,source=/srv/x,target=/home/jenkins2", "/home/jenkins", Kind.OK);
        assertMountCheck(
                descriptor, "type=bind,source=/srv/x,target=/home/jenkins/workspace2", "/home/jenkins", Kind.OK);
        assertMountCheck(descriptor, "type=tmpfs,destination=/home/jenkins", "/home/jenkins", Kind.OK);
        assertMountCheck(
                descriptor,
                "type=bind,source=/srv/ref,target=/home/jenkins/workspace/ref,readonly",
                "/home/jenkins",
                Kind.OK);
        assertMountCheck(descriptor, "type=volume,target=/home/jenkins", "/home/jenkins", Kind.OK);
        assertMountCheck(descriptor, "type=bind,source=/home/jenkins,target=/home/jenkins", null, Kind.OK);
        assertMountCheck(descriptor, "type=bind,source=/home/jenkins,target=/home/jenkins", "", Kind.OK);

        // Windows containers use drive letters, backslashes, and paths that ignore case
        assertMountCheck(
                descriptor,
                "type=bind,source=D:\\ws,target=c:\\users\\jenkins\\workspace",
                "C:\\Users\\Jenkins",
                Kind.WARNING);
        assertMountCheck(descriptor, "type=bind,source=D:\\ws,target=C:/Users", "C:\\Users\\Jenkins\\", Kind.WARNING);
        assertMountCheck(
                descriptor, "type=bind,source=D:\\m2,target=C:\\Users\\Jenkins\\.m2", "C:\\Users\\Jenkins", Kind.OK);

        // without a remote FS root the agent uses the image's working directory, which the form cannot know
        final FormValidation unchecked =
                descriptor.doCheckMountsString("type=bind,source=/home/jenkins,target=/home/jenkins", " ");
        assertThat(unchecked.kind, is(Kind.OK));
        assertThat(unchecked.getMessage(), is((String) null));

        // a syntax error is still an error
        assertMountCheck(descriptor, "type=bind,source=/home/jenkins", "/home/jenkins", Kind.ERROR);
    }

    private static void assertMountCheck(
            DockerTemplateBase.DescriptorImpl descriptor, String mounts, String remoteFs, Kind expected) {
        assertThat(
                mounts + " with remoteFs " + remoteFs,
                descriptor.doCheckMountsString(mounts, remoteFs).kind,
                is(expected));
    }

    @Test
    void fillContainerConfigGivenVolumesFrom() {
        testFillContainerVolumesFrom("randomContainer", "aContainer", new VolumesFrom("aContainer"));
        testFillContainerVolumesFrom("containerRO", "aContainer:ro", new VolumesFrom("aContainer", AccessMode.ro));
        testFillContainerVolumesFrom("containerRW", "aContainer:rw", new VolumesFrom("aContainer", AccessMode.rw));
    }

    private static void testFillContainerVolumesFrom(
            String imageName, String volumesFromStringToSet, VolumesFrom... expectedVolumesFromSet) {
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase(imageName);
        instanceUnderTest.setVolumesFromString(volumesFromStringToSet);

        instanceUnderTest.fillContainerConfig(mockCmd);

        verify(mockHostConfig).withVolumesFrom(expectedVolumesFromSet);
    }

    @Test
    void validateSysctlsString() {
        final DockerTemplateBase.DescriptorImpl descriptor = new DockerTemplateBase.DescriptorImpl();

        assertThat(descriptor.doCheckSysctlsString("").kind, is(FormValidation.Kind.OK));
        assertThat(
                descriptor.doCheckSysctlsString("net.ipv4.tcp_keepalive_time=1234").kind, is(FormValidation.Kind.OK));
        assertThat(descriptor.doCheckSysctlsString("no-equals-sign").kind, is(FormValidation.Kind.ERROR));
        assertThat(descriptor.doCheckSysctlsString("=1234").kind, is(FormValidation.Kind.ERROR));
        assertThat(descriptor.doCheckSysctlsString("   ").kind, is(FormValidation.Kind.OK));
        assertThat(descriptor.doCheckSysctlsString(" =1234").kind, is(FormValidation.Kind.ERROR));
        assertThat(descriptor.doCheckSysctlsString("\t=1234").kind, is(FormValidation.Kind.ERROR));
        assertThat(
                descriptor.doCheckSysctlsString(
                                "net.ipv4.tcp_keepalive_time=1234\n   \nnet.ipv4.tcp_keepalive_intvl=10")
                        .kind,
                is(FormValidation.Kind.OK));
    }

    @Test
    void fillContainerConfigGivenSysctlsThenSetsSysctls() {
        // null/empty values result in no value being set
        testFillContainerSysctls("null", null, false, null);
        testFillContainerSysctls("empty", "", false, null);
        testFillContainerSysctls("spaces", "\n\n", false, null);

        // anything else, we should set things
        testFillContainerSysctls(
                "one", "net.ipv4.tcp_keepalive_time=1234", true, Map.of("net.ipv4.tcp_keepalive_time", "1234"));
        testFillContainerSysctls(
                "multiple",
                "net.ipv4.tcp_keepalive_time=1234\n\nnet.ipv4.tcp_keepalive_intvl=10\n",
                true,
                Map.of("net.ipv4.tcp_keepalive_time", "1234", "net.ipv4.tcp_keepalive_intvl", "10"));
    }

    private static void testFillContainerSysctls(
            final String imageName,
            final String sysctlsStringToSet,
            final boolean sysctlsStringExpectedToSet,
            final Map<String, String> expectedSysctls) {
        final CreateContainerCmd mockCmd = mock(CreateContainerCmd.class);
        final HostConfig mockHostConfig = mock(HostConfig.class);
        when(mockCmd.getHostConfig()).thenReturn(mockHostConfig);
        final DockerTemplateBase instanceUnderTest = new DockerTemplateBase(imageName);
        instanceUnderTest.setSysctlsString(sysctlsStringToSet);

        instanceUnderTest.fillContainerConfig(mockCmd);

        if (sysctlsStringExpectedToSet) {
            verify(mockHostConfig, times(1)).withSysctls(expectedSysctls);
        } else {
            verify(mockHostConfig, never()).withSysctls(any());
        }
    }
}
