package com.nirima.jenkins.plugins.docker.action;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;

import hudson.model.FreeStyleBuild;
import hudson.model.User;
import java.util.List;
import java.util.Map;
import jenkins.model.experimentalflags.UserExperimentalFlagsProperty;
import org.htmlunit.html.HtmlElement;
import org.htmlunit.html.HtmlPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class DockerDetailFactoryTest {

    private static final String CONTAINER_ID = "5703b34f17d5fec7bbff2f360c0b6c3d0b952f65aabbccddeeff001122334455";
    private static final String IMAGE_ID = "sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    private JenkinsRule j;

    @BeforeEach
    void setUp(JenkinsRule rule) throws Exception {
        j = rule;
        j.jenkins.setSecurityRealm(j.createDummySecurityRealm());
        User.getById("new", true).addProperty(new UserExperimentalFlagsProperty(Map.of("new-build-page.flag", "true")));
        User.getById("classic", true)
                .addProperty(new UserExperimentalFlagsProperty(Map.of("new-build-page.flag", "false")));
    }

    @Test
    void containerIsADetail() throws Exception {
        FreeStyleBuild b = j.buildAndAssertSuccess(j.createFreeStyleProject());
        b.addAction(new DockerBuildAction("tcp://docker:2375", CONTAINER_ID, null));
        b.save();

        HtmlPage page = page("new", b.getUrl());
        assertThat(legacyCards(page), empty());
        assertThat(detailTexts(page), hasItem("5703b34f17d5"));
        assertThat(page.querySelector("a.jenkins-details__item[href$='/" + b.getUrl() + "docker']"), notNullValue());
    }

    @Test
    void imageWithOneTagIsADetail() throws Exception {
        FreeStyleBuild b = j.buildAndAssertSuccess(j.createFreeStyleProject());
        b.addAction(new DockerBuildImageAction(
                "tcp://docker:2375", IMAGE_ID, List.of("example/app:1.0"), false, false, false, false));
        b.save();

        HtmlPage page = page("new", b.getUrl());
        assertThat(legacyCards(page), empty());
        assertThat(detailTexts(page), hasItem("example/app:1.0"));
    }

    @Test
    void imagesWithSeveralTagsAreListedInADialog() throws Exception {
        FreeStyleBuild b = j.buildAndAssertSuccess(j.createFreeStyleProject());
        b.addAction(new DockerBuildImageAction(
                "tcp://docker:2375",
                IMAGE_ID,
                List.of("example/app:1.0", "example/app:latest"),
                false,
                false,
                false,
                false));
        b.save();

        HtmlPage page = page("new", b.getUrl());
        assertThat(legacyCards(page), empty());
        assertThat(detailTexts(page), hasItem("example/app:1.0"));
        String dialog = openDialog("new", b.getUrl(), "example/app:1.0");
        assertThat(dialog, containsString("example/app:latest"));
        assertThat(dialog, containsString("0123456789ab"));
    }

    @Test
    void classicBuildPageKeepsTheSummary() throws Exception {
        FreeStyleBuild b = j.buildAndAssertSuccess(j.createFreeStyleProject());
        b.addAction(new DockerBuildAction("tcp://docker:2375", CONTAINER_ID, null));
        b.addAction(new DockerBuildImageAction(
                "tcp://docker:2375", IMAGE_ID, List.of("example/app:1.0"), false, false, false, false));
        b.save();

        String text = page("classic", b.getUrl()).getVisibleText();
        assertThat(text, containsString("Docker build metadata"));
        assertThat(text, containsString(CONTAINER_ID));
        assertThat(text, containsString("Docker image build metadata"));
    }

    @Test
    void buildWithoutDockerHasNoDetails() throws Exception {
        FreeStyleBuild b = j.buildAndAssertSuccess(j.createFreeStyleProject());

        HtmlPage page = page("new", b.getUrl());
        assertThat(
                page.querySelectorAll(".jenkins-details__item").stream()
                        .filter(n -> n.asXml().contains("logo-docker"))
                        .toList(),
                empty());
    }

    /**
     * The text of the dialog the button opens, which is loaded with JavaScript.
     */
    private String openDialog(String user, String url, String button) throws Exception {
        try (JenkinsRule.WebClient wc = j.createWebClient().login(user)) {
            HtmlPage page = wc.goTo(url);
            page.<HtmlElement>getFirstByXPath("//button[contains(., '" + button + "')]")
                    .click();
            wc.waitForBackgroundJavaScript(10000);
            return ((HtmlElement) page.querySelector(".jenkins-dialog")).asNormalizedText();
        }
    }

    private HtmlPage page(String user, String url) throws Exception {
        try (JenkinsRule.WebClient wc =
                j.createWebClient().withJavaScriptEnabled(false).login(user)) {
            return wc.goTo(url);
        }
    }

    private static List<String> detailTexts(HtmlPage page) {
        return page.querySelectorAll(".jenkins-details__item").stream()
                .map(n -> n.getTextContent().strip())
                .toList();
    }

    /**
     * The contents of the Legacy card, if there is one with any. Cores before 2.595 show the card even when it's empty.
     */
    private static List<String> legacyCards(HtmlPage page) {
        return page.querySelectorAll(".jenkins-card").stream()
                .filter(card -> card.querySelector(".jenkins-card__title")
                        .getTextContent()
                        .strip()
                        .equals("Legacy"))
                .map(card -> card.querySelector(".jenkins-card__content")
                        .getTextContent()
                        .strip())
                .filter(text -> !text.isEmpty())
                .toList();
    }
}
