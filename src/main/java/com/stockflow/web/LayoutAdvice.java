
package com.stockflow.web;

import com.stockflow.security.Actor;
import com.stockflow.service.ActivityService;
import com.stockflow.service.AdminService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice(assignableTypes = {HomePages.class, CatalogPages.class, WorkflowPages.class, AdminPages.class, DocumentPages.class})
public class LayoutAdvice {
    private final AdminService admin;
    private final ActivityService activity;

    public LayoutAdvice(AdminService admin, ActivityService activity) {
        this.admin = admin;
        this.activity = activity;
    }

    @ModelAttribute
    void layout(@AuthenticationPrincipal Actor actor, HttpServletRequest request, Model model) {
        model.addAttribute("applicationName", admin.applicationName());
        model.addAttribute("actor", actor);
        model.addAttribute("currentPath", request.getRequestURI());
        String queue = request.getParameter("queue");
        model.addAttribute("currentRoute", queue == null ? request.getRequestURI() : request.getRequestURI() + "?queue=" + queue);
        if (actor != null) {
            model.addAttribute("unread", activity.unread(actor));
        }
    }
}
