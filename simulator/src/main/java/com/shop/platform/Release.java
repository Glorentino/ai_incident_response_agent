package com.shop.platform;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component 
public class Release {
    private static final Logger log = LoggerFactory.getLogger(Release.class);
    private static final String STABLE_VERSION = "1.4.0";

    public record Snapshot(String version, Instant deployedAt, String previousVersion) {}

    private volatile Snapshot current = new Snapshot(STABLE_VERSION, Instant.now(), null);

    public synchronized void deploy(String version) {
        if (version.equals(current.version())) {
            return;
        }

        current = new Snapshot(version, Instant.now(), current.version());
        log.atInfo()
            .addKeyValue("version", version)
            .addKeyValue("previousVersion", current.previousVersion())
            .log("Deployment completed");
    }

    public void rollback() {
        deploy(STABLE_VERSION);
    }

    public boolean isStable() {
        return STABLE_VERSION.equals(current.version());
    }

    public Snapshot current() {
        return current;
    }
}
