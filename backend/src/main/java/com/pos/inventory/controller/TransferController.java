package com.pos.inventory.controller;

import com.pos.common.security.RequirePermission;
import com.pos.inventory.dto.TransferDtos.ReceiveRequest;
import com.pos.inventory.dto.TransferDtos.SendRequest;
import com.pos.inventory.dto.TransferDtos.Transfer;
import com.pos.inventory.service.TransferService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Stock transfers")
@RestController
@RequestMapping("/inventory/transfers")
@RequiredArgsConstructor
public class TransferController {

    private final TransferService transfers;

    public record CancelRequest(@NotBlank @Size(max = 300) String reason) {}

    @Operation(summary = "Transfers of my branch; direction IN, OUT or ALL; status SENT, RECEIVED or CANCELLED")
    @GetMapping
    @RequirePermission("inventory.stock.read")
    public List<Transfer> list(@RequestParam(defaultValue = "ALL") String direction, @RequestParam(required = false) String status) {
        return transfers.list(direction, status);
    }

    @GetMapping("/{id}")
    @RequirePermission("inventory.stock.read")
    public Transfer get(@PathVariable long id) {
        return transfers.get(id);
    }

    @Operation(summary = "Send stock from my branch to another")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("inventory.transfers.write")
    public Transfer send(@Valid @RequestBody SendRequest req) {
        return transfers.send(req);
    }

    @Operation(summary = "Receive a transfer at my branch (give quantities only if something was short)")
    @PostMapping("/{id}/receive")
    @RequirePermission("inventory.transfers.write")
    public Transfer receive(@PathVariable long id, @Valid @RequestBody(required = false) ReceiveRequest req) {
        return transfers.receive(id, req);
    }

    @Operation(summary = "Cancel a transfer still on the way; the stock comes back to the sender")
    @PostMapping("/{id}/cancel")
    @RequirePermission("inventory.transfers.write")
    public Transfer cancel(@PathVariable long id, @Valid @RequestBody CancelRequest req) {
        return transfers.cancel(id, req.reason().trim());
    }
}
