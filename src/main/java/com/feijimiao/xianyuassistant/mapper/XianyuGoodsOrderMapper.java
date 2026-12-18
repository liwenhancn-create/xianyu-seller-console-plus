package com.feijimiao.xianyuassistant.mapper;

import com.feijimiao.xianyuassistant.entity.XianyuGoodsOrder;
import org.apache.ibatis.annotations.*;

import java.util.List;

/**
 * 商品订单Mapper
 */
@Mapper
public interface XianyuGoodsOrderMapper {
    
    @Insert("INSERT INTO xianyu_goods_order (xianyu_account_id, xianyu_goods_id, xy_goods_id, pnm_id, order_id, buyer_user_id, buyer_user_name, sid, content, state, fail_reason, confirm_state, goods_title, sku_name, order_create_time, pay_success_time, consign_time, total_price, buy_num) " +
            "VALUES (#{xianyuAccountId}, #{xianyuGoodsId}, #{xyGoodsId}, #{pnmId}, #{orderId}, #{buyerUserId}, #{buyerUserName}, #{sid}, #{content}, #{state}, #{failReason}, #{confirmState}, #{goodsTitle}, #{skuName}, #{orderCreateTime}, #{paySuccessTime}, #{consignTime}, #{totalPrice}, #{buyNum})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(XianyuGoodsOrder record);
    
    @Select("SELECT * FROM xianyu_goods_order WHERE xianyu_account_id = #{accountId} ORDER BY create_time DESC")
    List<XianyuGoodsOrder> selectByAccountId(@Param("accountId") Long accountId);

    /**
     * 按创建时间区间查询订单（左闭右开，参数格式 yyyy-MM-dd HH:mm:ss），用于每日经营日报统计。
     */
    @Select("SELECT * FROM xianyu_goods_order WHERE create_time >= #{start} AND create_time < #{end}")
    List<XianyuGoodsOrder> selectByCreateTimeRange(@Param("start") String start, @Param("end") String end);

    /** 订单总数，用于诊断包统计（只读计数，不返回任何订单内容）。 */
    @Select("SELECT COUNT(*) FROM xianyu_goods_order")
    long countAll();

    /** 最近 N 条发货失败订单（state=-1），供诊断包「最近失败原因」摘要使用（不取买家信息与金额）。 */
    @Select("SELECT id, xianyu_account_id, xy_goods_id, order_id, state, fail_reason, create_time "
            + "FROM xianyu_goods_order WHERE state = -1 ORDER BY create_time DESC LIMIT #{limit}")
    @Results({
            @Result(property = "id", column = "id"),
            @Result(property = "xianyuAccountId", column = "xianyu_account_id"),
            @Result(property = "xyGoodsId", column = "xy_goods_id"),
            @Result(property = "orderId", column = "order_id"),
            @Result(property = "state", column = "state"),
            @Result(property = "failReason", column = "fail_reason"),
            @Result(property = "createTime", column = "create_time")
    })
    List<XianyuGoodsOrder> selectRecentFailed(@Param("limit") int limit);
    
    @Delete("DELETE FROM xianyu_goods_order WHERE xianyu_account_id = #{accountId}")
    int deleteByAccountId(@Param("accountId") Long accountId);
    
    @Select("<script>" +
            "SELECT r.*, " +
            "g.title as goods_title " +
            "FROM xianyu_goods_order r " +
            "LEFT JOIN xianyu_goods g ON r.xy_goods_id = g.xy_good_id " +
            "WHERE r.xianyu_account_id = #{accountId} " +
            "<if test='xyGoodsId != null and xyGoodsId != \"\"'>" +
            "AND r.xy_goods_id = #{xyGoodsId} " +
            "</if>" +
            "<if test='state != null'>" +
            "AND r.state = #{state} " +
            "</if>" +
            "<if test='keyword != null and keyword != \"\"'>" +
            "AND (g.title LIKE '%' || #{keyword} || '%' OR r.sku_name LIKE '%' || #{keyword} || '%' OR r.buyer_user_name LIKE '%' || #{keyword} || '%' OR r.content LIKE '%' || #{keyword} || '%') " +
            "</if>" +
            "ORDER BY r.create_time DESC " +
            "LIMIT #{limit} OFFSET #{offset}" +
            "</script>")
    @Results({
        @Result(property = "id", column = "id"),
        @Result(property = "xianyuAccountId", column = "xianyu_account_id"),
        @Result(property = "xianyuGoodsId", column = "xianyu_goods_id"),
        @Result(property = "xyGoodsId", column = "xy_goods_id"),
        @Result(property = "pnmId", column = "pnm_id"),
        @Result(property = "orderId", column = "order_id"),
        @Result(property = "buyerUserId", column = "buyer_user_id"),
        @Result(property = "buyerUserName", column = "buyer_user_name"),
        @Result(property = "sid", column = "sid"),
        @Result(property = "content", column = "content"),
        @Result(property = "state", column = "state"),
        @Result(property = "failReason", column = "fail_reason"),
        @Result(property = "confirmState", column = "confirm_state"),
        @Result(property = "createTime", column = "create_time"),
        @Result(property = "goodsTitle", column = "goods_title"),
        @Result(property = "skuName", column = "sku_name"),
        @Result(property = "orderCreateTime", column = "order_create_time"),
        @Result(property = "paySuccessTime", column = "pay_success_time"),
        @Result(property = "consignTime", column = "consign_time"),
        @Result(property = "totalPrice", column = "total_price"),
        @Result(property = "buyNum", column = "buy_num")
    })
    List<XianyuGoodsOrder> selectByAccountIdWithPage(
            @Param("accountId") Long accountId,
            @Param("xyGoodsId") String xyGoodsId,
            @Param("state") Integer state,
            @Param("keyword") String keyword,
            @Param("limit") int limit,
            @Param("offset") int offset);
    
    @Select("<script>" +
            "SELECT COUNT(*) FROM xianyu_goods_order r " +
            "LEFT JOIN xianyu_goods g ON r.xy_goods_id = g.xy_good_id " +
            "WHERE r.xianyu_account_id = #{accountId} " +
            "<if test='xyGoodsId != null and xyGoodsId != \"\"'>" +
            "AND r.xy_goods_id = #{xyGoodsId} " +
            "</if>" +
            "<if test='state != null'>" +
            "AND r.state = #{state} " +
            "</if>" +
            "<if test='keyword != null and keyword != \"\"'>" +
            "AND (g.title LIKE '%' || #{keyword} || '%' OR r.sku_name LIKE '%' || #{keyword} || '%' OR r.buyer_user_name LIKE '%' || #{keyword} || '%' OR r.content LIKE '%' || #{keyword} || '%') " +
            "</if>" +
            "</script>")
    long countByAccountId(@Param("accountId") Long accountId, @Param("xyGoodsId") String xyGoodsId, @Param("state") Integer state, @Param("keyword") String keyword);
    
    @Update("UPDATE xianyu_goods_order SET state = #{state} WHERE id = #{id}")
    int updateState(@Param("id") Long id, @Param("state") Integer state);
    
    @Update("UPDATE xianyu_goods_order SET state = #{state}, content = #{content} WHERE id = #{id}")
    int updateStateAndContent(@Param("id") Long id, @Param("state") Integer state, @Param("content") String content);

    /**
     * 更新订单状态。
     *
     * <p>写失败/待核对状态时的幂等守卫：已发货成功（state=1）的记录不允许被后续
     * 异常路径改写成失败，否则会出现"买家已收到卡密、页面显示发货失败"并触发
     * 补发或人工重发。写成 state=1 本身不受限制。</p>
     */
    @Update("UPDATE xianyu_goods_order SET state = #{state}, content = #{content}, fail_reason = #{failReason} "
            + "WHERE id = #{id} AND (#{state} = 1 OR state IS NULL OR state != 1)")
    int updateStateContentAndFailReason(@Param("id") Long id, @Param("state") Integer state, @Param("content") String content, @Param("failReason") String failReason);
    
    @Select("SELECT * FROM xianyu_goods_order WHERE xianyu_account_id = #{accountId} AND xy_goods_id = #{xyGoodsId} AND order_id = #{orderId} LIMIT 1")
    XianyuGoodsOrder selectByOrderId(@Param("accountId") Long accountId, @Param("xyGoodsId") String xyGoodsId, @Param("orderId") String orderId);

    @Select("SELECT * FROM xianyu_goods_order WHERE xianyu_account_id = #{accountId} AND order_id = #{orderId} LIMIT 1")
    XianyuGoodsOrder selectByAccountIdAndOrderId(@Param("accountId") Long accountId, @Param("orderId") String orderId);

    /**
     * 同一订单是否已由「另一条记录」完成发货。
     *
     * <p>同一订单可能存在多条记录（事件推送与 API 兜底各自入库），只看 LIMIT 1 会漏判，
     * 因此这里按条件计数，用于发货前的重复触发拦截。</p>
     */
    @Select("SELECT COUNT(1) FROM xianyu_goods_order " +
            "WHERE xianyu_account_id = #{accountId} AND order_id = #{orderId} " +
            "AND state = 1 AND (#{recordId} IS NULL OR id != #{recordId})")
    int countDeliveredByOtherRecord(@Param("accountId") Long accountId,
                                    @Param("orderId") String orderId,
                                    @Param("recordId") Long recordId);

    @Select("<script>" +
            "SELECT COUNT(DISTINCT CASE WHEN order_id IS NULL OR order_id = '' THEN 'record:' || id ELSE order_id END) " +
            "FROM xianyu_goods_order WHERE xianyu_account_id = #{accountId} AND buyer_user_id = #{buyerUserId} " +
            "<if test='orderId != null and orderId != \"\"'>AND (order_id IS NULL OR order_id != #{orderId}) </if>" +
            "<if test='xyGoodsId != null and xyGoodsId != \"\"'>AND xy_goods_id = #{xyGoodsId} </if>" +
            "</script>")
    int countOtherOrdersByBuyer(@Param("accountId") Long accountId,
                                @Param("buyerUserId") String buyerUserId,
                                @Param("orderId") String orderId,
                                @Param("xyGoodsId") String xyGoodsId);
    
    @Update("UPDATE xianyu_goods_order SET confirm_state = 1 WHERE xianyu_account_id = #{accountId} AND order_id = #{orderId}")
    int updateConfirmState(@Param("accountId") Long accountId, @Param("orderId") String orderId);
    
    @Select("SELECT * FROM xianyu_goods_order WHERE xianyu_account_id = #{accountId} AND pnm_id = #{pnmId}")
    XianyuGoodsOrder selectByPnmId(@Param("accountId") Long accountId, @Param("pnmId") String pnmId);

    @Select("SELECT COUNT(*) FROM xianyu_goods_order WHERE date(create_time) = date('now', '-1 day', 'localtime')")
    int countYesterdayOrders();

    /** 统计账号最近连续发货失败次数（state=-1，24小时内，用于告警触发）。 */
    @Select("SELECT COUNT(*) FROM xianyu_goods_order "
            + "WHERE xianyu_account_id = #{accountId} AND state = -1 "
            + "AND create_time >= datetime('now', 'localtime', '-1 day')")
    int countRecentFailures(@Param("accountId") Long accountId);

    @Select("SELECT COUNT(*) FROM xianyu_goods_order WHERE state = 1")
    int countDeliverySuccess();

    @Select("SELECT COUNT(*) FROM xianyu_goods_order WHERE state = -1")
    int countDeliveryFail();

    @Select("SELECT COUNT(*) FROM xianyu_goods_order")
    int countAllOrders();

    @Select("<script>SELECT COUNT(*) FROM xianyu_goods_order <where><choose><when test='scope.accountIds == null'></when><when test='scope.accountIds.isEmpty()'>1 = 0</when><otherwise>xianyu_account_id IN <foreach collection='scope.accountIds' item='accountId' open='(' separator=',' close=')'>#{accountId}</foreach></otherwise></choose></where></script>")
    int countAllOrdersScoped(@Param("scope") com.feijimiao.xianyuassistant.service.DataPanelAccountScope scope);

    @Select("SELECT COUNT(*) FROM xianyu_goods_order WHERE date(create_time) = #{date}")
    int countOrdersByDate(@Param("date") String date);

    @Select("<script>SELECT COUNT(*) FROM xianyu_goods_order WHERE date(create_time) = #{date} <choose><when test='scope.accountIds == null'></when><when test='scope.accountIds.isEmpty()'>AND 1 = 0</when><otherwise>AND xianyu_account_id IN <foreach collection='scope.accountIds' item='accountId' open='(' separator=',' close=')'>#{accountId}</foreach></otherwise></choose></script>")
    int countOrdersByDateScoped(@Param("date") String date, @Param("scope") com.feijimiao.xianyuassistant.service.DataPanelAccountScope scope);

    @Select("<script>" +
            "SELECT r.*, g.title as goods_title " +
            "FROM xianyu_goods_order r " +
            "LEFT JOIN xianyu_goods g ON r.xy_goods_id = g.xy_good_id " +
            "WHERE 1=1 " +
            "<if test='accountId != null'>" +
            "AND r.xianyu_account_id = #{accountId} " +
            "</if>" +
            "<if test='xyGoodsId != null and xyGoodsId != \"\"'>" +
            "AND r.xy_goods_id = #{xyGoodsId} " +
            "</if>" +
            "<if test='orderStatus != null'>" +
            "AND r.state = #{orderStatus} " +
            "</if>" +
            "<if test='keyword != null and keyword != \"\"'>" +
            "AND (g.title LIKE '%' || #{keyword} || '%' OR r.sku_name LIKE '%' || #{keyword} || '%' OR r.buyer_user_name LIKE '%' || #{keyword} || '%' OR r.content LIKE '%' || #{keyword} || '%') " +
            "</if>" +
            "ORDER BY r.create_time DESC " +
            "LIMIT #{limit} OFFSET #{offset}" +
            "</script>")
    @Results({
        @Result(property = "id", column = "id"),
        @Result(property = "xianyuAccountId", column = "xianyu_account_id"),
        @Result(property = "xianyuGoodsId", column = "xianyu_goods_id"),
        @Result(property = "xyGoodsId", column = "xy_goods_id"),
        @Result(property = "pnmId", column = "pnm_id"),
        @Result(property = "orderId", column = "order_id"),
        @Result(property = "buyerUserId", column = "buyer_user_id"),
        @Result(property = "buyerUserName", column = "buyer_user_name"),
        @Result(property = "sid", column = "sid"),
        @Result(property = "content", column = "content"),
        @Result(property = "state", column = "state"),
        @Result(property = "failReason", column = "fail_reason"),
        @Result(property = "confirmState", column = "confirm_state"),
        @Result(property = "createTime", column = "create_time"),
        @Result(property = "goodsTitle", column = "goods_title"),
        @Result(property = "skuName", column = "sku_name"),
        @Result(property = "orderCreateTime", column = "order_create_time"),
        @Result(property = "paySuccessTime", column = "pay_success_time"),
        @Result(property = "consignTime", column = "consign_time"),
        @Result(property = "totalPrice", column = "total_price"),
        @Result(property = "buyNum", column = "buy_num")
    })
    List<XianyuGoodsOrder> selectByConditionWithPage(
            @Param("accountId") Long accountId,
            @Param("xyGoodsId") String xyGoodsId,
            @Param("orderStatus") Integer orderStatus,
            @Param("keyword") String keyword,
            @Param("limit") int limit,
            @Param("offset") int offset);

    @Select("<script>" +
            "SELECT COUNT(*) FROM xianyu_goods_order r " +
            "LEFT JOIN xianyu_goods g ON r.xy_goods_id = g.xy_good_id " +
            "WHERE 1=1 " +
            "<if test='accountId != null'>" +
            "AND r.xianyu_account_id = #{accountId} " +
            "</if>" +
            "<if test='xyGoodsId != null and xyGoodsId != \"\"'>" +
            "AND r.xy_goods_id = #{xyGoodsId} " +
            "</if>" +
            "<if test='orderStatus != null'>" +
            "AND r.state = #{orderStatus} " +
            "</if>" +
            "<if test='keyword != null and keyword != \"\"'>" +
            "AND (g.title LIKE '%' || #{keyword} || '%' OR r.sku_name LIKE '%' || #{keyword} || '%' OR r.buyer_user_name LIKE '%' || #{keyword} || '%' OR r.content LIKE '%' || #{keyword} || '%') " +
            "</if>" +
            "</script>")
    long countByCondition(@Param("accountId") Long accountId, @Param("xyGoodsId") String xyGoodsId, @Param("orderStatus") Integer orderStatus, @Param("keyword") String keyword);

    @Select("SELECT COUNT(*) FROM xianyu_goods_order WHERE state = 1 AND date(create_time) = #{date}")
    int countDeliverySuccessByDate(@Param("date") String date);

    @Select("<script>SELECT COUNT(*) FROM xianyu_goods_order WHERE state = 1 AND date(create_time) = #{date} <choose><when test='scope.accountIds == null'></when><when test='scope.accountIds.isEmpty()'>AND 1 = 0</when><otherwise>AND xianyu_account_id IN <foreach collection='scope.accountIds' item='accountId' open='(' separator=',' close=')'>#{accountId}</foreach></otherwise></choose></script>")
    int countDeliverySuccessByDateScoped(@Param("date") String date, @Param("scope") com.feijimiao.xianyuassistant.service.DataPanelAccountScope scope);

    @Select("SELECT COUNT(*) FROM xianyu_goods_order WHERE state = -1 AND date(create_time) = #{date}")
    int countDeliveryFailByDate(@Param("date") String date);

    @Select("<script>SELECT COUNT(*) FROM xianyu_goods_order WHERE state = -1 AND date(create_time) = #{date} <choose><when test='scope.accountIds == null'></when><when test='scope.accountIds.isEmpty()'>AND 1 = 0</when><otherwise>AND xianyu_account_id IN <foreach collection='scope.accountIds' item='accountId' open='(' separator=',' close=')'>#{accountId}</foreach></otherwise></choose></script>")
    int countDeliveryFailByDateScoped(@Param("date") String date, @Param("scope") com.feijimiao.xianyuassistant.service.DataPanelAccountScope scope);

    @Select("SELECT COALESCE(SUM(CAST(total_price AS REAL)), 0) FROM xianyu_goods_order WHERE state = 1 AND confirm_state = 1")
    double sumDeliverySuccessAmount();

    @Select("<script>SELECT COALESCE(SUM(CAST(total_price AS REAL)), 0) FROM xianyu_goods_order WHERE state = 1 AND confirm_state = 1 <choose><when test='scope.accountIds == null'></when><when test='scope.accountIds.isEmpty()'>AND 1 = 0</when><otherwise>AND xianyu_account_id IN <foreach collection='scope.accountIds' item='accountId' open='(' separator=',' close=')'>#{accountId}</foreach></otherwise></choose></script>")
    double sumDeliverySuccessAmountScoped(@Param("scope") com.feijimiao.xianyuassistant.service.DataPanelAccountScope scope);

    @Update("UPDATE xianyu_goods_order SET sku_name = #{skuName} WHERE id = #{id}")
    int updateSkuName(@Param("id") Long id, @Param("skuName") String skuName);

    @Update("UPDATE xianyu_goods_order SET delivery_phase = #{deliveryPhase} WHERE id = #{id}")
    int updateDeliveryPhase(@Param("id") Long id, @Param("deliveryPhase") String deliveryPhase);

    @Update("UPDATE xianyu_goods_order SET buyer_user_name = #{buyerUserName}, order_create_time = #{orderCreateTime}, pay_success_time = #{paySuccessTime}, consign_time = #{consignTime}, sku_name = #{skuName}, goods_title = #{goodsTitle}, total_price = #{totalPrice}, buy_num = #{buyNum} WHERE id = #{id}")
    int updateOrderDetail(@Param("id") Long id, @Param("buyerUserName") String buyerUserName, @Param("orderCreateTime") String orderCreateTime, @Param("paySuccessTime") String paySuccessTime, @Param("consignTime") String consignTime, @Param("skuName") String skuName, @Param("goodsTitle") String goodsTitle, @Param("totalPrice") String totalPrice, @Param("buyNum") Integer buyNum);

    @Select("SELECT COALESCE(SUM(CAST(total_price AS REAL)), 0) FROM xianyu_goods_order WHERE state = 1 AND confirm_state = 1 AND date(create_time) = #{date}")
    double sumDeliverySuccessAmountByDate(@Param("date") String date);

    @Select("<script>SELECT COALESCE(SUM(CAST(total_price AS REAL)), 0) FROM xianyu_goods_order WHERE state = 1 AND confirm_state = 1 AND date(create_time) = #{date} <choose><when test='scope.accountIds == null'></when><when test='scope.accountIds.isEmpty()'>AND 1 = 0</when><otherwise>AND xianyu_account_id IN <foreach collection='scope.accountIds' item='accountId' open='(' separator=',' close=')'>#{accountId}</foreach></otherwise></choose></script>")
    double sumDeliverySuccessAmountByDateScoped(@Param("date") String date, @Param("scope") com.feijimiao.xianyuassistant.service.DataPanelAccountScope scope);

    @Select("SELECT COALESCE(SUM(CAST(total_price AS REAL)), 0) FROM xianyu_goods_order WHERE state = 1 AND confirm_state = 1 AND date(create_time) >= #{startDate} AND date(create_time) <= #{endDate}")
    double sumDeliverySuccessAmountByDateRange(@Param("startDate") String startDate, @Param("endDate") String endDate);

    @Select("<script>SELECT COALESCE(SUM(CAST(total_price AS REAL)), 0) FROM xianyu_goods_order WHERE state = 1 AND confirm_state = 1 AND date(create_time) &gt;= #{startDate} AND date(create_time) &lt;= #{endDate} <choose><when test='scope.accountIds == null'></when><when test='scope.accountIds.isEmpty()'>AND 1 = 0</when><otherwise>AND xianyu_account_id IN <foreach collection='scope.accountIds' item='accountId' open='(' separator=',' close=')'>#{accountId}</foreach></otherwise></choose></script>")
    double sumDeliverySuccessAmountByDateRangeScoped(@Param("startDate") String startDate, @Param("endDate") String endDate, @Param("scope") com.feijimiao.xianyuassistant.service.DataPanelAccountScope scope);

    /**
     * 成交商品排行（按订单数降序）
     * 仅统计发货成功的记录
     */
    @Select("SELECT xy_goods_id AS goodsId, MAX(goods_title) AS goodsTitle, COUNT(*) AS orderCount, " +
            "COALESCE(SUM(CAST(total_price AS REAL)), 0) AS totalAmount " +
            "FROM xianyu_goods_order WHERE state = 1 " +
            "GROUP BY xy_goods_id ORDER BY orderCount DESC LIMIT #{limit}")
    List<java.util.Map<String, Object>> selectTopGoodsByOrders(@Param("limit") int limit);

    @Select("<script>SELECT xy_goods_id AS goodsId, MAX(goods_title) AS goodsTitle, COUNT(*) AS orderCount, COALESCE(SUM(CAST(total_price AS REAL)), 0) AS totalAmount FROM xianyu_goods_order WHERE state = 1 <choose><when test='scope.accountIds == null'></when><when test='scope.accountIds.isEmpty()'>AND 1 = 0</when><otherwise>AND xianyu_account_id IN <foreach collection='scope.accountIds' item='accountId' open='(' separator=',' close=')'>#{accountId}</foreach></otherwise></choose> GROUP BY xy_goods_id ORDER BY orderCount DESC LIMIT #{limit}</script>")
    List<java.util.Map<String, Object>> selectTopGoodsByOrdersScoped(@Param("limit") int limit, @Param("scope") com.feijimiao.xianyuassistant.service.DataPanelAccountScope scope);

    /**
     * 按账号分组的订单统计（指定日期）
     */
    @Select("SELECT xianyu_account_id AS accountId, " +
            "COUNT(*) AS orderCount, " +
            "SUM(CASE WHEN state = 1 THEN 1 ELSE 0 END) AS successCount, " +
            "SUM(CASE WHEN state = -1 THEN 1 ELSE 0 END) AS failCount, " +
            "COALESCE(SUM(CASE WHEN state = 1 AND confirm_state = 1 THEN CAST(total_price AS REAL) ELSE 0 END), 0) AS amount " +
            "FROM xianyu_goods_order WHERE date(create_time) = #{date} " +
            "GROUP BY xianyu_account_id ORDER BY orderCount DESC")
    List<java.util.Map<String, Object>> selectAccountCompareByDate(@Param("date") String date);

    @Select("<script>SELECT xianyu_account_id AS accountId, COUNT(*) AS orderCount, SUM(CASE WHEN state = 1 THEN 1 ELSE 0 END) AS successCount, SUM(CASE WHEN state = -1 THEN 1 ELSE 0 END) AS failCount, COALESCE(SUM(CASE WHEN state = 1 AND confirm_state = 1 THEN CAST(total_price AS REAL) ELSE 0 END), 0) AS amount FROM xianyu_goods_order WHERE date(create_time) = #{date} <choose><when test='scope.accountIds == null'></when><when test='scope.accountIds.isEmpty()'>AND 1 = 0</when><otherwise>AND xianyu_account_id IN <foreach collection='scope.accountIds' item='accountId' open='(' separator=',' close=')'>#{accountId}</foreach></otherwise></choose> GROUP BY xianyu_account_id ORDER BY orderCount DESC</script>")
    List<java.util.Map<String, Object>> selectAccountCompareByDateScoped(@Param("date") String date, @Param("scope") com.feijimiao.xianyuassistant.service.DataPanelAccountScope scope);

    @Select("<script>SELECT r.*, g.title AS goods_title FROM xianyu_goods_order r LEFT JOIN xianyu_goods g ON r.xy_goods_id = g.xy_good_id WHERE 1=1 <if test='accountId != null'>AND r.xianyu_account_id = #{accountId} </if><if test='xyGoodsId != null and xyGoodsId != &quot;&quot;'>AND r.xy_goods_id = #{xyGoodsId} </if><if test='orderStatus != null'>AND r.state = #{orderStatus} </if><if test='keyword != null and keyword != &quot;&quot;'>AND (g.title LIKE '%' || #{keyword} || '%' OR r.sku_name LIKE '%' || #{keyword} || '%' OR r.buyer_user_name LIKE '%' || #{keyword} || '%' OR r.content LIKE '%' || #{keyword} || '%') </if><choose><when test='scope.accountIds == null'></when><when test='scope.accountIds.isEmpty()'>AND 1 = 0 </when><otherwise>AND r.xianyu_account_id IN <foreach collection='scope.accountIds' item='visibleId' open='(' separator=',' close=')'>#{visibleId}</foreach> </otherwise></choose>ORDER BY r.create_time DESC LIMIT #{limit} OFFSET #{offset}</script>")
    @Results(value = {
            @Result(property = "id", column = "id"),
            @Result(property = "xianyuAccountId", column = "xianyu_account_id"),
            @Result(property = "xianyuGoodsId", column = "xianyu_goods_id"),
            @Result(property = "xyGoodsId", column = "xy_goods_id"),
            @Result(property = "pnmId", column = "pnm_id"),
            @Result(property = "orderId", column = "order_id"),
            @Result(property = "buyerUserId", column = "buyer_user_id"),
            @Result(property = "buyerUserName", column = "buyer_user_name"),
            @Result(property = "sid", column = "sid"),
            @Result(property = "content", column = "content"),
            @Result(property = "state", column = "state"),
            @Result(property = "failReason", column = "fail_reason"),
            @Result(property = "confirmState", column = "confirm_state"),
            @Result(property = "createTime", column = "create_time"),
            @Result(property = "goodsTitle", column = "goods_title"),
            @Result(property = "skuName", column = "sku_name"),
            @Result(property = "orderCreateTime", column = "order_create_time"),
            @Result(property = "paySuccessTime", column = "pay_success_time"),
            @Result(property = "consignTime", column = "consign_time"),
            @Result(property = "totalPrice", column = "total_price"),
            @Result(property = "buyNum", column = "buy_num")
    })
    List<XianyuGoodsOrder> selectByConditionWithPageScoped(
            @Param("accountId") Long accountId,
            @Param("xyGoodsId") String xyGoodsId,
            @Param("orderStatus") Integer orderStatus,
            @Param("keyword") String keyword,
            @Param("limit") int limit,
            @Param("offset") int offset,
            @Param("scope") com.feijimiao.xianyuassistant.service.DataPanelAccountScope scope);

    @Select("<script>SELECT COUNT(*) FROM xianyu_goods_order r LEFT JOIN xianyu_goods g ON r.xy_goods_id = g.xy_good_id WHERE 1=1 <if test='accountId != null'>AND r.xianyu_account_id = #{accountId} </if><if test='xyGoodsId != null and xyGoodsId != &quot;&quot;'>AND r.xy_goods_id = #{xyGoodsId} </if><if test='orderStatus != null'>AND r.state = #{orderStatus} </if><if test='keyword != null and keyword != &quot;&quot;'>AND (g.title LIKE '%' || #{keyword} || '%' OR r.sku_name LIKE '%' || #{keyword} || '%' OR r.buyer_user_name LIKE '%' || #{keyword} || '%' OR r.content LIKE '%' || #{keyword} || '%') </if><choose><when test='scope.accountIds == null'></when><when test='scope.accountIds.isEmpty()'>AND 1 = 0 </when><otherwise>AND r.xianyu_account_id IN <foreach collection='scope.accountIds' item='visibleId' open='(' separator=',' close=')'>#{visibleId}</foreach> </otherwise></choose></script>")
    long countByConditionScoped(@Param("accountId") Long accountId,
                                @Param("xyGoodsId") String xyGoodsId,
                                @Param("orderStatus") Integer orderStatus,
                                @Param("keyword") String keyword,
                                @Param("scope") com.feijimiao.xianyuassistant.service.DataPanelAccountScope scope);
}
