package com.fitness.mall.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fitness.common.BusinessException;
import com.fitness.mall.dto.AddressRequest;
import com.fitness.mall.entity.MallAddress;
import com.fitness.mall.mapper.MallAddressMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class AddressService {

    private final MallAddressMapper addressMapper;

    public AddressService(MallAddressMapper addressMapper) {
        this.addressMapper = addressMapper;
    }

    public List<MallAddress> list(Long userId) {
        return addressMapper.selectList(new LambdaQueryWrapper<MallAddress>()
                .eq(MallAddress::getUserId, userId)
                .orderByDesc(MallAddress::getIsDefault).orderByDesc(MallAddress::getId));
    }

    @Transactional
    public MallAddress create(Long userId, AddressRequest req) {
        Long count = addressMapper.selectCount(new LambdaQueryWrapper<MallAddress>().eq(MallAddress::getUserId, userId));
        boolean makeDefault = (req.isDefault() != null && req.isDefault() == 1) || count == null || count == 0;
        if (makeDefault) {
            clearDefault(userId);
        }
        MallAddress a = new MallAddress();
        a.setUserId(userId);
        apply(a, req);
        a.setIsDefault(makeDefault ? 1 : 0);
        addressMapper.insert(a);
        return a;
    }

    @Transactional
    public MallAddress update(Long userId, Long id, AddressRequest req) {
        MallAddress a = requireOwned(userId, id);
        apply(a, req);
        if (req.isDefault() != null && req.isDefault() == 1) {
            clearDefault(userId);
            a.setIsDefault(1);
        } else if (req.isDefault() != null && req.isDefault() == 0) {
            a.setIsDefault(0);
        }
        addressMapper.updateById(a);
        return a;
    }

    public void delete(Long userId, Long id) {
        requireOwned(userId, id);
        addressMapper.deleteById(id);
    }

    @Transactional
    public void setDefault(Long userId, Long id) {
        MallAddress a = requireOwned(userId, id);
        clearDefault(userId);
        a.setIsDefault(1);
        addressMapper.updateById(a);
    }

    public MallAddress getOwned(Long userId, Long id) {
        return requireOwned(userId, id);
    }

    private void clearDefault(Long userId) {
        // 先确认存在默认地址再 UPDATE：无条件 UPDATE 在无匹配行时会对 idx_address_user 加间隙锁，
        // 多用户并发新增地址时互相阻塞并触发 InnoDB 死锁（压测发现）
        Long defaults = addressMapper.selectCount(new LambdaQueryWrapper<MallAddress>()
                .eq(MallAddress::getUserId, userId).eq(MallAddress::getIsDefault, 1));
        if (defaults == null || defaults == 0) {
            return;
        }
        addressMapper.update(null, new LambdaUpdateWrapper<MallAddress>()
                .eq(MallAddress::getUserId, userId).eq(MallAddress::getIsDefault, 1)
                .set(MallAddress::getIsDefault, 0));
    }

    private void apply(MallAddress a, AddressRequest req) {
        a.setReceiver(req.receiver().trim());
        a.setPhone(req.phone().trim());
        a.setProvince(req.province().trim());
        a.setCity(req.city().trim());
        a.setDistrict(req.district().trim());
        a.setDetail(req.detail().trim());
    }

    private MallAddress requireOwned(Long userId, Long id) {
        MallAddress a = addressMapper.selectById(id);
        if (a == null) {
            throw new BusinessException(404, "收货地址不存在");
        }
        if (!userId.equals(a.getUserId())) {
            throw new BusinessException(403, "无权访问该收货地址");
        }
        return a;
    }
}
