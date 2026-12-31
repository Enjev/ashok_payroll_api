package com.jeevantech.payroll.entity.audit;

import com.jeevantech.payroll.util.ClientIp;
import com.jeevantech.payroll.audit.ActorContext;
import org.hibernate.envers.RevisionListener;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Listener that populates revision metadata with current user information.
 */
public class CustomRevisionListener implements RevisionListener {

    @Override
    public void newRevision(Object revisionEntity) {
        CustomRevisionEntity revision = (CustomRevisionEntity) revisionEntity;
        
        revision.setUsername(ActorContext.current().usernameOrSystem());

        // Get IP address from request
        try {
            ServletRequestAttributes attributes = 
                    (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null) {
                String ipAddress = ClientIp.of(attributes.getRequest());
                revision.setIpAddress(ipAddress);
            }
        } catch (Exception e) {
            // Ignore - IP address is optional
        }
    }
}

