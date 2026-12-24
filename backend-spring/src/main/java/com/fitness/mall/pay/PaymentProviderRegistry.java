package com.fitness.mall.pay;

import com.fitness.common.BusinessException;
import com.fitness.mall.enums.PaymentChannel;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Component
public class PaymentProviderRegistry {

    private final Map<PaymentChannel, PaymentProvider> providers = new EnumMap<>(PaymentChannel.class);

    public PaymentProviderRegistry(List<PaymentProvider> providerList) {
        for (PaymentProvider p : providerList) {
            providers.put(p.channel(), p);
        }
    }

    public PaymentProvider get(PaymentChannel channel) {
        PaymentProvider p = providers.get(channel);
        if (p == null) {
            throw new BusinessException(400, "不支持的支付渠道");
        }
        return p;
    }
}
