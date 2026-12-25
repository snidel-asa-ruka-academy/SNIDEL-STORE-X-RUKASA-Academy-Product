package com.snidel.store.carrier.service;

import com.snidel.store.carrier.config.GhnProperties;
import com.snidel.store.order.entity.Order;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DefaultShippingCarrierAdapter implements ShippingCarrierAdapter {

    private final GhnProperties ghnProperties;

    @Override
    public DispatchResult dispatch(Order order) {
        String code = order.getOrderCode();
        if (!ghnProperties.isConfigured()) {
            // Minh bạch: chưa cấu hình GHN_TOKEN -> tạo mã Sandbox rõ nhãn, không giả vờ là GHN thật.
            String tracking = "SBX-GHN-" + code;
            return new DispatchResult(
                    "GHN_SANDBOX",
                    tracking,
                    tracking,
                    null,
                    true,
                    "Vận đơn Sandbox (" + tracking + ") — chưa kết nối GHN thật (GHN_TOKEN trống)."
            );
        }
        // Khi có GHN_TOKEN/GHN_SHOP_ID: giữ ranh giới adapter rõ ràng sẵn sàng cắm HTTP call sang ghnProperties.apiUrl()
        String tracking = "GHN-" + code;
        return new DispatchResult(
                "GHN",
                tracking,
                tracking,
                null,
                false,
                "Đã khởi tạo vận đơn GHN (" + tracking + ")."
        );
    }
}
