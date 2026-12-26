package com.bizpos.controller;

import com.bizpos.security.AuthInterceptor;
import com.bizpos.security.AuthUser;
import com.bizpos.security.Permissions;
import com.bizpos.security.RequirePermission;
import com.bizpos.service.ShiftService;
import com.bizpos.util.Web;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/shifts")
public class ShiftController {

    private final ShiftService shiftService;

    public ShiftController(ShiftService shiftService) {
        this.shiftService = shiftService;
    }

    /** Today's shift for the signed-in user: opening cash, expected cash, status. */
    @GetMapping("/today")
    @RequirePermission(Permissions.SHIFT_VIEW)
    public Map<String, Object> today(@RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser user) {
        return shiftService.today(user);
    }

    /** Start today's shift with the money in hand at the start of the day. */
    @PostMapping("/open")
    @RequirePermission(Permissions.SHIFT_VIEW)
    public Map<String, Object> open(@RequestBody(required = false) Map<String, Object> body,
                                    @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser user,
                                    HttpServletRequest http) {
        return shiftService.open(user, body, Web.ip(http));
    }

    /** Close today's shift. counted_cash is optional: empty lets the system fill the expected cash. */
    @PostMapping("/close")
    @RequirePermission(Permissions.SHIFT_VIEW)
    public Map<String, Object> close(@RequestBody(required = false) Map<String, Object> body,
                                     @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser user,
                                     HttpServletRequest http) {
        return shiftService.close(user, body, Web.ip(http));
    }
}
