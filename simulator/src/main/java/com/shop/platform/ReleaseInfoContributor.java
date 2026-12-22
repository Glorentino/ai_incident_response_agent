package com.shop.platform;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.boot.actuate.info.Info;
import org.springframework.boot.actuate.info.InfoContributor;
import org.springframework.stereotype.Component;

@Component 
public class ReleaseInfoContributor implements InfoContributor{
    private final Release release;

    public ReleaseInfoContributor (
        Release release
    ) {
        this.release = release;
    }

    @Override 
    public void contribute(Info.Builder builder) {
        Release.Snapshot current = release.current();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("version", current.version());
        details.put("deployedAt", current.deployedAt());
        details.put("previousVersion", current.previousVersion());
        builder.withDetail("release", details);
    }
}
