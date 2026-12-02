package com.lgt.scheduler.monitor.api;

import com.lgt.scheduler.common.ApiResponse;
import com.lgt.scheduler.monitor.dto.WsTicketResponse;
import com.lgt.scheduler.monitor.websocket.WsTicketService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * WebSocket 握手票据接口，必须携带管理令牌。
 *
 * @author lgt
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class WsTicketController {

    private final WsTicketService wsTicketService;

    /**
     * 签发 30 秒有效、单次使用的 WebSocket 票据。
     */
    @PostMapping("/ws-ticket")
    public ApiResponse<WsTicketResponse> issueTicket() {
        return ApiResponse.ok(new WsTicketResponse(
                wsTicketService.issue(), WsTicketService.TICKET_TTL_SECONDS));
    }
}
