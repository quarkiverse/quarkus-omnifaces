package io.quarkus.omnifaces.runtime.graal;

import jakarta.el.ELResolver;
import jakarta.faces.context.FacesContext;

import org.apache.myfaces.core.extensions.quarkus.runtime.spi.QuarkusCdiELResolver;
import org.apache.myfaces.el.DefaultELResolverBuilder;

import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;

/**
 * Replaces {@code DefaultELResolverBuilder.getCDIELResolver}, which calls {@code BeanManager.getELResolver()}. CDI 5
 * (Quarkus 4) removed that method from {@code BeanManager} and moved it to {@code ELAwareBeanManager}, so the native
 * image build fails with "Discovered unresolved method during parsing".
 * <p>
 * On Quarkus, MyFaces uses {@code QuarkusELResolverBuilder}, which already overrides this method to return a
 * {@link QuarkusCdiELResolver}. The substitution returns the same, so behavior does not change.
 * <p>
 * Remove it once MyFaces no longer references {@code BeanManager.getELResolver()}.
 */
@TargetClass(DefaultELResolverBuilder.class)
public final class SubstituteDefaultELResolverBuilder {

    @Substitute
    protected ELResolver getCDIELResolver(FacesContext facesContext) {
        return new QuarkusCdiELResolver();
    }
}
