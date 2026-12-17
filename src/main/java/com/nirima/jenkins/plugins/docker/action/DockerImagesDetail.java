package com.nirima.jenkins.plugins.docker.action;

import com.nirima.jenkins.plugins.docker.Messages;
import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.model.Run;
import java.util.List;
import jenkins.model.details.Detail;
import org.kohsuke.accmod.Restricted;
import org.kohsuke.accmod.restrictions.NoExternalUse;

/**
 * The images a build built, listed in a dialog as there's more than one or an image has several tags.
 */
@Restricted(NoExternalUse.class)
public class DockerImagesDetail extends Detail {

    private final List<DockerDetailFactory.DockerImage> images;

    DockerImagesDetail(@NonNull Run<?, ?> run, @NonNull List<DockerDetailFactory.DockerImage> images) {
        super(run);
        this.images = images;
    }

    public List<DockerDetailFactory.DockerImage> getImages() {
        return images;
    }

    @Override
    public String getIconClassName() {
        return DockerDetailFactory.ICON;
    }

    @Override
    public String getDisplayName() {
        if (images.size() == 1) {
            return images.get(0).getName();
        }
        return Messages.DockerImagesDetail_displayName(images.size());
    }
}
