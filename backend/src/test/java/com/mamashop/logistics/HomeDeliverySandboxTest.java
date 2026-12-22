package com.mamashop.logistics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mamashop.logistics.config.EcpayLogisticsProperties;
import com.mamashop.logistics.dto.HomeParcel;
import com.mamashop.logistics.dto.HomeParcel.PackageSize;
import com.mamashop.logistics.dto.LabelFormResponse;
import com.mamashop.logistics.entity.Shipment;
import com.mamashop.logistics.repository.ShipmentRepository;
import com.mamashop.logistics.service.CvsMapService;
import com.mamashop.logistics.service.EcpayLogisticsGateway;
import com.mamashop.logistics.service.ShipmentService;
import com.mamashop.order.entity.Order;
import com.mamashop.order.entity.OrderStatus;
import com.mamashop.order.entity.PaymentMethod;
import com.mamashop.order.repository.OrderRepository;
import com.mamashop.order.service.AdminOrderService;
import com.mamashop.shipping.entity.ShippingMethodCode;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;

/**
 * 黑貓宅配：用 ShipmentService 實際組出的欄位，真的連到綠界物流測試環境建立物流單、列印託運單。
 * 會連外網、依賴綠界的測試環境，所以平常（含 CI）不跑。
 * 本機要跑：ECPAY_SANDBOX_TEST=true mvnw test -Dtest=HomeDeliverySandboxTest
 *
 * <p>資料庫用 mock 代替（這裡要驗證的是「綠界接不接受我們送的資料」），
 * 存進資料庫、改訂單狀態的部分由 ShipmentIntegrationTest 測。
 */
@EnabledIfEnvironmentVariable(named = "ECPAY_SANDBOX_TEST", matches = "true")
class HomeDeliverySandboxTest {

    private final EcpayLogisticsProperties properties = new EcpayLogisticsProperties(true, "2000933",
            "XBERn1YOvpM9nfZc", "h1ONHk4P4yqbl5LK", true, "https://logistics-stage.ecpay.com.tw",
            "https://shop.example.com", "王媽媽", "0911222333", "832", "高雄市林園區林園北路100號");
    private final EcpayLogisticsGateway gateway = new EcpayLogisticsGateway(properties);
    private final OrderRepository orderRepository = mock(OrderRepository.class);
    private final ShipmentRepository shipmentRepository = mock(ShipmentRepository.class);
    private final AdminOrderService adminOrderService = mock(AdminOrderService.class);
    private final ShipmentService service = new ShipmentService(orderRepository, shipmentRepository, adminOrderService,
            new CvsMapService(properties), gateway, properties);

    @Test
    void createHomeShipmentOnSandbox_cashOnDelivery_thenPrintLabel() {
        String orderNo = "M" + System.currentTimeMillis() % 1_000_000_000_000L;
        Order order = new Order();
        order.setOrderNo(orderNo);
        order.setShippingMethod(ShippingMethodCode.HOME_DELIVERY);
        order.setStatus(OrderStatus.PROCESSING);
        order.setPaymentMethod(PaymentMethod.COD);
        order.setTotalAmount(new BigDecimal("1010.00"));
        order.setRecipientName("陳小美");
        order.setRecipientPhone("0922333444");
        order.setShippingAddress("台北市中正區重慶南路一段122號");
        when(orderRepository.findForUpdateByOrderNo(orderNo)).thenReturn(Optional.of(order));
        when(orderRepository.findByOrderNo(orderNo)).thenReturn(Optional.of(order));

        service.createShipment(orderNo, 0, 1L, null, new HomeParcel(PackageSize.SIZE_90, "100"));

        // 綠界接受、回應簽章驗證通過，取得託運單號後才會走到出貨
        ArgumentCaptor<Shipment> saved = ArgumentCaptor.forClass(Shipment.class);
        verify(shipmentRepository).save(saved.capture());
        Shipment shipment = saved.getValue();
        assertThat(shipment.getLogisticsSubType()).isEqualTo("TCAT");
        assertThat(shipment.getBookingNote()).matches("\\d{10,}");
        assertThat(shipment.getStatusCode()).isEqualTo(300);
        verify(adminOrderService).ship(eq(orderNo), anyLong(), eq(shipment.getBookingNote()), any(), anyString());

        // 列印託運單：綠界回傳可以列印的頁面
        when(shipmentRepository.findFirstByOrderIdOrderByIdDesc(any())).thenReturn(Optional.of(shipment));
        LabelFormResponse label = service.labelForm(orderNo);
        assertThat(label.action()).isEqualTo("https://logistics-stage.ecpay.com.tw/helper/printTradeDocument");
        String page = gateway.post("/helper/printTradeDocument", label.fields());
        assertThat(page).doesNotContain("CheckMacValue Error").isNotBlank();
    }
}
