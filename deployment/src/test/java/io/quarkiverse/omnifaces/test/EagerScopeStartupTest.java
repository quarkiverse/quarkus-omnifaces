package io.quarkiverse.omnifaces.test;

import java.util.concurrent.atomic.AtomicInteger;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.RequestScoped;
import jakarta.faces.view.ViewScoped;

import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.omnifaces.cdi.Eager;

import io.quarkus.test.QuarkusExtensionTest;

/**
 * Only application eager beans (no requestURI, no viewId) may be created at boot. OmniFaces creates request and
 * view eager beans itself when the matching request or view arrives.
 */
public class EagerScopeStartupTest {

    static final AtomicInteger APP_CREATED = new AtomicInteger();
    static final AtomicInteger REQUEST_CREATED = new AtomicInteger();
    static final AtomicInteger VIEW_CREATED = new AtomicInteger();

    @Eager
    @ApplicationScoped
    public static class AppEagerBean {
        @PostConstruct
        void init() {
            APP_CREATED.incrementAndGet();
        }
    }

    @Eager(requestURI = "/eager-request")
    @RequestScoped
    public static class RequestEagerBean {
        @PostConstruct
        void init() {
            REQUEST_CREATED.incrementAndGet();
        }
    }

    @Eager(viewId = "/eager-view.xhtml")
    @ViewScoped
    public static class ViewEagerBean implements java.io.Serializable {
        @PostConstruct
        void init() {
            VIEW_CREATED.incrementAndGet();
        }
    }

    @RegisterExtension
    static final QuarkusExtensionTest unitTest = new QuarkusExtensionTest()
            .setArchiveProducer(() -> ShrinkWrap.create(JavaArchive.class)
                    .addClasses(AppEagerBean.class, RequestEagerBean.class, ViewEagerBean.class));

    @Test
    public void onlyApplicationEagerBeansStartAtBoot() {
        Assertions.assertEquals(1, APP_CREATED.get(), "application @Eager bean must be created at boot");
        Assertions.assertEquals(0, REQUEST_CREATED.get(), "@Eager(requestURI) bean must not be created at boot");
        Assertions.assertEquals(0, VIEW_CREATED.get(), "@Eager(viewId) bean must not be created at boot");
    }
}
