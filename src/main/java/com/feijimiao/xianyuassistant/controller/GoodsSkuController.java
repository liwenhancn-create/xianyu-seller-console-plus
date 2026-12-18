package com.feijimiao.xianyuassistant.controller;

import com.feijimiao.xianyuassistant.common.ResultObject;
import com.feijimiao.xianyuassistant.context.UserContext;
import com.feijimiao.xianyuassistant.entity.XianyuGoodsInfo;
import com.feijimiao.xianyuassistant.exception.BusinessException;
import com.feijimiao.xianyuassistant.rbac.annotation.RequirePermission;
import com.feijimiao.xianyuassistant.rbac.service.RbacService;
import com.feijimiao.xianyuassistant.entity.XianyuGoodsSku;
import com.feijimiao.xianyuassistant.entity.XianyuGoodsSkuProperty;
import com.feijimiao.xianyuassistant.service.GoodsInfoService;
import com.feijimiao.xianyuassistant.service.GoodsSkuService;
import com.feijimiao.xianyuassistant.service.GoodsSkuPropertyService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/goods-sku")
@RequirePermission("goods:read")
public class GoodsSkuController {

    @Autowired
    private GoodsSkuService goodsSkuService;

    @Autowired
    private GoodsSkuPropertyService goodsSkuPropertyService;

    @Autowired
    private GoodsInfoService goodsInfoService;

    @Autowired
    private RbacService rbacService;

    private void assertGoodsVisible(String xyGoodsId) {
        XianyuGoodsInfo goods = goodsInfoService.getByXyGoodId(xyGoodsId);
        rbacService.assertAccountVisible(UserContext.getUserId(), goods == null ? null : goods.getXianyuAccountId());
    }

    @PostMapping("/list")
    public ResultObject<List<XianyuGoodsSku>> listByGoodsId(@RequestParam("xyGoodsId") String xyGoodsId) {
        try {
            assertGoodsVisible(xyGoodsId);
            List<XianyuGoodsSku> skuList = goodsSkuService.listByXyGoodsId(xyGoodsId);
            return ResultObject.success(skuList);
        } catch (BusinessException e) {
            return ResultObject.failed(e.getCode(), e.getMessage());
        }
    }

    @PostMapping("/detail")
    public ResultObject<Map<String, Object>> skuDetail(@RequestParam("xyGoodsId") String xyGoodsId) {
        try {
            assertGoodsVisible(xyGoodsId);
            List<XianyuGoodsSku> skuList = goodsSkuService.listByXyGoodsId(xyGoodsId);
            List<XianyuGoodsSkuProperty> propertyList = goodsSkuPropertyService.listByXyGoodsId(xyGoodsId);
            Map<String, Object> data = new HashMap<>();
            data.put("skuList", skuList);
            data.put("propertyList", propertyList);
            return ResultObject.success(data);
        } catch (BusinessException e) {
            return ResultObject.failed(e.getCode(), e.getMessage());
        }
    }
}
