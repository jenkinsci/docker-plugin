package com.nirima.jenkins.plugins.docker;

import static org.junit.jupiter.api.Assertions.assertEquals;

import hudson.model.FreeStyleProject;
import io.jenkins.docker.connector.DockerComputerAttachConnector;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.Issue;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class DockerJobTemplatePropertyTest {

    @Issue({"JENKINS-61699", "1157"})
    @Test
    void jobApiJsonWithDefinedTemplateReturnsJson(JenkinsRule j) throws Exception {
        FreeStyleProject project = j.createFreeStyleProject("job with docker template");
        DockerTemplate template = new DockerTemplate(
                new DockerTemplateBase("jenkins/agent:latest"),
                new DockerComputerAttachConnector(),
                "docker-label",
                "1");
        project.addProperty(new DockerJobTemplateProperty("docker", template));

        JSONObject json = j.getJSON(project.getUrl() + "api/json?depth=1").getJSONObject();

        JSONObject property = findTemplateProperty(json.getJSONArray("property"));
        assertEquals("docker", property.getString("cloudname"));
        JSONObject exportedTemplate = property.getJSONObject("template");
        assertEquals("jenkins/agent:latest", exportedTemplate.getString("image"));
        assertEquals("docker-label", exportedTemplate.getString("labelString"));
    }

    @Issue({"JENKINS-61699", "1157"})
    @Test
    void jobApiJsonAtDefaultDepthReturnsJson(JenkinsRule j) throws Exception {
        FreeStyleProject project = j.createFreeStyleProject("job with docker template");
        DockerTemplate template = new DockerTemplate(
                new DockerTemplateBase("jenkins/agent:latest"),
                new DockerComputerAttachConnector(),
                "docker-label",
                "1");
        project.addProperty(new DockerJobTemplateProperty("docker", template));

        JSONObject json = j.getJSON(project.getUrl() + "api/json").getJSONObject();

        assertEquals("job with docker template", json.getString("name"));
    }

    @Test
    void cloneWithLabelPreservesTimeouts(JenkinsRule j) {
        DockerTemplate template = new DockerTemplate(
                new DockerTemplateBase("jenkins/agent:latest"),
                new DockerComputerAttachConnector(),
                "docker-label",
                "1");
        template.setPullTimeout(300);
        template.setStopTimeout(25);

        DockerTemplate queued = template.cloneWithLabel("queued");

        assertEquals("queued", queued.getLabelString());
        assertEquals(300, queued.getPullTimeout());
        assertEquals(25, queued.getStopTimeout());
    }

    private static JSONObject findTemplateProperty(JSONArray properties) {
        for (Object o : properties) {
            JSONObject property = (JSONObject) o;
            if (DockerJobTemplateProperty.class.getName().equals(property.optString("_class"))) {
                return property;
            }
        }
        throw new AssertionError("No DockerJobTemplateProperty in " + properties);
    }
}
