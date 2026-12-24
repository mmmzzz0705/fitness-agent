package com.fitness.mall.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fitness.mall.dto.AddressRequest;
import com.fitness.mall.entity.MallAddress;
import com.fitness.mall.mapper.MallAddressMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AddressServiceTest {

    @Mock
    MallAddressMapper addressMapper;

    @InjectMocks
    AddressService addressService;

    @BeforeAll
    static void initTableInfo() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(configuration, "");
        TableInfoHelper.initTableInfo(assistant, MallAddress.class);
    }

    private static AddressRequest request(int isDefault) {
        return new AddressRequest("张三", "13800000001", "广东省", "深圳市", "南山区", "科技园 1 号", isDefault);
    }

    @Test
    void createFirstAddressSkipsClearDefaultUpdate() {
        when(addressMapper.selectCount(any())).thenReturn(0L);

        MallAddress created = addressService.create(1L, request(1));

        assertEquals(1, created.getIsDefault());
        verify(addressMapper, never()).update(any(), any(LambdaUpdateWrapper.class));
        verify(addressMapper).insert(any(MallAddress.class));
    }

    @Test
    void createNewDefaultClearsExistingDefault() {
        when(addressMapper.selectCount(any())).thenReturn(1L, 1L);

        MallAddress created = addressService.create(1L, request(1));

        assertEquals(1, created.getIsDefault());
        ArgumentCaptor<LambdaUpdateWrapper<MallAddress>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(addressMapper).update(any(), captor.capture());
        verify(addressMapper).insert(any(MallAddress.class));
    }

    @Test
    void createNonDefaultDoesNotTouchExistingDefault() {
        when(addressMapper.selectCount(any())).thenReturn(2L);

        MallAddress created = addressService.create(1L, request(0));

        assertEquals(0, created.getIsDefault());
        verify(addressMapper, never()).update(any(), any(LambdaUpdateWrapper.class));
    }
}
