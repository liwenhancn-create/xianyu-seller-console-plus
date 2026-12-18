package com.feijimiao.xianyuassistant.controller;

import com.feijimiao.xianyuassistant.common.ResultObject;
import com.feijimiao.xianyuassistant.rbac.annotation.RequirePermission;
import com.feijimiao.xianyuassistant.controller.dto.*;
import com.feijimiao.xianyuassistant.service.KamiConfigService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/kami-config")
@RequirePermission("kami:read")
public class KamiConfigController {

    @Autowired
    private KamiConfigService kamiConfigService;

    @PostMapping("/save")
    @RequirePermission("kami:write")
    public ResultObject<KamiConfigRespDTO> saveOrUpdateConfig(@Valid @RequestBody KamiConfigReqDTO reqDTO) {
        log.info("保存卡密配置请求: id={}, xianyuAccountId={}", reqDTO.getId(), reqDTO.getXianyuAccountId());
        return kamiConfigService.createOrUpdateConfig(reqDTO);
    }

    @PostMapping("/list")
    public ResultObject<List<KamiConfigRespDTO>> getConfigsByAccountId(@RequestParam("xianyuAccountId") Long xianyuAccountId) {
        return kamiConfigService.getConfigsByAccountId(xianyuAccountId);
    }

    @PostMapping("/detail")
    public ResultObject<KamiConfigRespDTO> getConfigById(@RequestParam("id") Long id) {
        return kamiConfigService.getConfigById(id);
    }

    @PostMapping("/delete")
    @RequirePermission("kami:write")
    public ResultObject<Void> deleteConfig(@RequestParam("id") Long id) {
        return kamiConfigService.deleteConfig(id);
    }

    @PostMapping("/item/add")
    @RequirePermission("kami:write")
    public ResultObject<KamiItemRespDTO> addKamiItem(@Valid @RequestBody KamiItemReqDTO reqDTO) {
        return kamiConfigService.addKamiItem(reqDTO);
    }

    @PostMapping("/item/batchImport")
    @RequirePermission("kami:write")
    public ResultObject<Integer> batchImportKamiItems(@Valid @RequestBody KamiBatchImportReqDTO reqDTO) {
        return kamiConfigService.batchImportKamiItems(reqDTO);
    }

    @PostMapping("/item/list")
    public ResultObject<List<KamiItemRespDTO>> getKamiItemsByConfigId(@RequestParam("kamiConfigId") Long kamiConfigId) {
        return kamiConfigService.getKamiItemsByConfigId(kamiConfigId);
    }

    @PostMapping("/item/query")
    public ResultObject<List<KamiItemRespDTO>> queryKamiItems(@Valid @RequestBody KamiItemQueryReqDTO reqDTO) {
        return kamiConfigService.getKamiItemsByConfigIdWithFilter(reqDTO);
    }

    @PostMapping("/item/delete")
    @RequirePermission("kami:write")
    public ResultObject<Void> deleteKamiItem(@RequestParam("id") Long id) {
        return kamiConfigService.deleteKamiItem(id);
    }

    @PostMapping("/item/reset")
    @RequirePermission("kami:write")
    public ResultObject<Void> resetKamiItem(@RequestParam("id") Long id) {
        return kamiConfigService.resetKamiItem(id);
    }

    /** 人工确认预占卡密已交付（结果未知时的处置入口）。 */
    @PostMapping("/item/confirm-delivery")
    @RequirePermission("kami:write")
    public ResultObject<Void> confirmKamiItemDelivery(@RequestParam("id") Long id) {
        return kamiConfigService.confirmKamiItemDelivery(id);
    }

    /** 人工确认预占卡密未交付，释放回库存。 */
    @PostMapping("/item/release-reservation")
    @RequirePermission("kami:write")
    public ResultObject<Void> releaseKamiItemReservation(@RequestParam("id") Long id) {
        return kamiConfigService.releaseKamiItemReservation(id);
    }

    @PostMapping("/item/export")    @RequirePermission("kami:write")
    public ResultObject<List<KamiItemRespDTO>> exportKamiItems(@Valid @RequestBody KamiExportReqDTO reqDTO) {
        return kamiConfigService.exportKamiItems(reqDTO);
    }
}

