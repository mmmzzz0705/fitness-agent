package com.fitness.mall.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fitness.mall.entity.MallOrder;
import com.fitness.mall.entity.MallOrderStatusLog;
import com.fitness.mall.entity.MallPayment;
import com.fitness.mall.mapper.MallOrderMapper;
import com.fitness.mall.mapper.MallOrderStatusLogMapper;
import com.fitness.mall.mapper.MallPaymentMapper;
import com.fitness.mall.mq.MallMqConstants;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentSuccessHandlerTest {

    @Mock
    MallPaymentMapper paymentMapper;
    @Mock
    MallOrderMapper orderMapper;
    @Mock
    MallOrderStatusLogMapper statusLogMapper;
    @Mock
    OutboxService outboxService;

    @InjectMocks
    PaymentSuccessHandler handler;

    @BeforeAll
    static void initTableInfo() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(configuration, "");
        TableInfoHelper.initTableInfo(assistant, MallPayment.class);
        TableInfoHelper.initTableInfo(assistant, MallOrder.class);
        TableInfoHelper.initTableInfo(assistant, MallOrderStatusLog.class);
    }

    private MallPayment payment() {
        MallPayment p = new MallPayment();
        p.setId(1L);
        p.setPayNo("MP1");
        p.setOrderNo("MO1");
        p.setUserId(7L);
        p.setChannel("MOCK");
        p.setStatus("WAIT_PAY");
        return p;
    }

    @Test
    void duplicateSuccessCallbackIsIdempotent() {
        when(paymentMapper.selectOne(any())).thenReturn(payment());
        when(paymentMapper.update(isNull(), any())).thenReturn(0);

        handler.handleSuccess("MP1", "T1");

        verify(orderMapper, never()).update(any(), any());
        verify(statusLogMapper, never()).insert(any(MallOrderStatusLog.class));
        verify(outboxService, never()).append(any(), any(), any());
    }

    @Test
    void firstSuccessMarksOrderPaidAndAppendsOutboxEvent() {
        when(paymentMapper.selectOne(any())).thenReturn(payment());
        when(paymentMapper.update(isNull(), any())).thenReturn(1);
        MallOrder order = new MallOrder();
        order.setId(2L);
        order.setOrderNo("MO1");
        order.setUserId(7L);
        order.setStatus("WAIT_PAY");
        when(orderMapper.selectOne(any())).thenReturn(order);
        when(orderMapper.update(isNull(), any())).thenReturn(1);

        handler.handleSuccess("MP1", "T1");

        verify(statusLogMapper).insert(any(MallOrderStatusLog.class));
        verify(outboxService).append(eq(MallMqConstants.EXCHANGE), eq(MallMqConstants.RK_ORDER_PAID), any());
    }

    @Test
    void paymentSuccessAfterOrderClosedDoesNotEmitPaidEvent() {
        when(paymentMapper.selectOne(any())).thenReturn(payment());
        when(paymentMapper.update(isNull(), any())).thenReturn(1);
        MallOrder order = new MallOrder();
        order.setId(2L);
        order.setOrderNo("MO1");
        order.setStatus("CANCELLED");
        when(orderMapper.selectOne(any())).thenReturn(order);
        when(orderMapper.update(isNull(), any())).thenReturn(0);

        handler.handleSuccess("MP1", "T1");

        verify(statusLogMapper, never()).insert(any(MallOrderStatusLog.class));
        verify(outboxService, never()).append(any(), any(), any());
    }
}
