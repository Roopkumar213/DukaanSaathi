package com.dukaanai.backend.controller;

import com.dukaanai.backend.security.UserPrincipal;
import com.dukaanai.backend.service.DailyClose;
import com.dukaanai.backend.service.PurchasePlanner;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import static com.dukaanai.backend.service.ShopQuestions.INDIA;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/decisions")
public class DecisionController {
    private final PurchasePlanner planner;
    private final DailyClose closing;
    private final com.dukaanai.backend.service.CorrectionNames names;

    public record Alias(@NotBlank String productId,@NotNull @Size(max=40) String name) {}

    @GetMapping("/names")
    public Map<String,String> names(@AuthenticationPrincipal UserPrincipal user) {
        return names.names(shop(user));
    }

    @PutMapping("/names")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approve(@AuthenticationPrincipal UserPrincipal user,@Valid @RequestBody Alias alias) {
        names.approve(shop(user),alias.productId(),alias.name());
    }

    public record Request(@NotNull @PositiveOrZero @Digits(integer=8,fraction=2) BigDecimal budget,
                          @Min(1) @Max(60) int days, @Min(-50) @Max(200) int change,
                          @NotNull @Size(max=1000) Map<String,BigDecimal> incoming) {}

    private String shop(UserPrincipal user) {
        if (user.getShopId()==null) throw new IllegalArgumentException("Select a shop first");
        return user.getShopId();
    }

    @PutMapping("/supply")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@AuthenticationPrincipal UserPrincipal user, @Valid @RequestBody PurchasePlanner.Supply supply) {
        planner.save(shop(user),supply);
    }

    @PostMapping("/plan")
    public PurchasePlanner.Plan plan(@AuthenticationPrincipal UserPrincipal user, @Valid @RequestBody Request options) {
        return planner.plan(shop(user),options.budget,options.days,options.incoming,options.change);
    }

    @GetMapping("/close")
    public DailyClose.Summary close(@AuthenticationPrincipal UserPrincipal user,
            @RequestParam(name="date",required=false) String date) {
        return closing.read(shop(user),date==null ? LocalDate.now(INDIA) : LocalDate.parse(date));
    }

    @ExceptionHandler({IllegalArgumentException.class,java.time.DateTimeException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String,String> invalid() { return Map.of("message","Check the shop, date and amounts."); }
}
