package com.nirima.jenkins.plugins.docker.action;

import edu.umd.cs.findbugs.annotations.CheckForNull;
import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.Extension;
import hudson.model.Action;
import hudson.model.Run;
import java.util.ArrayList;
import java.util.List;
import jenkins.model.details.Detail;
import jenkins.model.details.DetailFactory;
import org.kohsuke.accmod.Restricted;
import org.kohsuke.accmod.restrictions.NoExternalUse;
import org.kohsuke.stapler.Stapler;
import org.kohsuke.stapler.StaplerRequest2;

/**
 * Shows the container a build ran in, and the images it built, in the details of the new build page.
 */
@Extension
@Restricted(NoExternalUse.class)
@SuppressWarnings("rawtypes")
public class DockerDetailFactory extends DetailFactory<Run> {

    static final String ICON = "symbol-logo-docker plugin-ionicons-api";

    @Override
    public Class<Run> type() {
        return Run.class;
    }

    @NonNull
    @Override
    public List<? extends Detail> createFor(@NonNull Run target) {
        Run<?, ?> run = target;
        List<Detail> details = new ArrayList<>();

        DockerBuildAction container = run.getAction(DockerBuildAction.class);
        if (container != null) {
            String containerId = container.getContainerId();
            if (containerId != null) {
                details.add(new DockerDetail(run, shortId(containerId), getUrl(run, container)));
            }
        }

        List<DockerImage> images = new ArrayList<>();
        for (DockerBuildImageAction action : run.getActions(DockerBuildImageAction.class)) {
            images.add(new DockerImage(action, getUrl(run, action)));
        }
        if (images.size() == 1 && images.get(0).getTags().size() <= 1) {
            DockerImage image = images.get(0);
            details.add(new DockerDetail(run, image.getName(), image.getUrl()));
        } else if (!images.isEmpty()) {
            details.add(new DockerImagesDetail(run, images));
        }
        return details;
    }

    /**
     * The short form of an ID that Docker shows, for example {@code 5703b34f17d5}.
     */
    @NonNull
    static String shortId(@NonNull String id) {
        String hash = id.startsWith("sha256:") ? id.substring("sha256:".length()) : id;
        return hash.length() > 12 ? hash.substring(0, 12) : hash;
    }

    @NonNull
    private static String getUrl(Run<?, ?> run, Action action) {
        StaplerRequest2 request = Stapler.getCurrentRequest2();
        String contextPath = request == null ? "" : request.getContextPath();
        return contextPath + "/" + run.getUrl() + action.getUrlName();
    }

    /**
     * A single fact, linking to the page with the full Docker build data.
     */
    @Restricted(NoExternalUse.class)
    public static class DockerDetail extends Detail {

        private final String displayName;
        private final String link;

        DockerDetail(@NonNull Run<?, ?> run, @NonNull String displayName, @NonNull String link) {
            super(run);
            this.displayName = displayName;
            this.link = link;
        }

        @Override
        public String getIconClassName() {
            return ICON;
        }

        @Override
        public String getDisplayName() {
            return displayName;
        }

        @Override
        public String getLink() {
            return link;
        }
    }

    /**
     * An image built by a build.
     */
    @Restricted(NoExternalUse.class)
    public static final class DockerImage {

        private final String id;
        private final List<String> tags;
        private final String host;
        private final String url;

        @SuppressWarnings("deprecation")
        DockerImage(@NonNull DockerBuildImageAction action, @NonNull String url) {
            this.id = action.containerId == null ? null : shortId(action.containerId);
            List<String> tags = new ArrayList<>();
            if (action.tags != null) {
                tags.addAll(action.tags);
            } else if (action.taggedId != null) {
                tags.add(action.taggedId);
            }
            this.tags = tags;
            this.host = action.containerHost;
            this.url = url;
        }

        /**
         * @return the tag of the image, or its ID if it has no tags
         */
        @NonNull
        public String getName() {
            if (!tags.isEmpty()) {
                return tags.get(0);
            }
            return id == null ? "" : id;
        }

        @CheckForNull
        public String getId() {
            return id;
        }

        @NonNull
        public List<String> getTags() {
            return tags;
        }

        @CheckForNull
        public String getHost() {
            return host;
        }

        @NonNull
        public String getUrl() {
            return url;
        }
    }
}
