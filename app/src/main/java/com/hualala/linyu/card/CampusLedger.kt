package com.hualala.linyu.card

import com.hualala.linyu.data.BillDateParser
import com.hualala.linyu.model.BillItem
import com.hualala.linyu.ui.MorphBar
import java.time.*
import java.time.format.DateTimeFormatter

internal data class LedgerItem(
    val date: LocalDate, val time:String, val name:String, val category:String, val cents:Long?,
    val status:String, val number:String="", val income:Boolean=false, val counted:Boolean=true,
    val pending:Boolean=false, val water:BillItem?=null
)
internal fun Record.asEntry(): LedgerItem {
    val group=when {
        recharge -> "充值"
        !expense -> "其他记录"
        listOf("食堂","餐","饭","面馆","小吃","咖啡","饮品","奶茶").any(detail::contains) -> "餐饮"
        listOf("超市","商店","便利","零售").any(detail::contains) -> "超市"
        else -> "其他"
    }
    return LedgerItem(date,time,detail,group,cents,if(expense || recharge)"已入账" else "不计入收支",
        income=recharge,counted=expense || recharge)
}
internal fun waterEntry(bill:BillItem, unpaid:Boolean, verified:Boolean):LedgerItem? {
    val dto=bill.consumeBillDTO
    val d=BillDateParser.parseLocalDateTime(dto.consumeDate)?.toLocalDate() ?: return null
    val cents=runCatching { dto.consumeMoney.toBigDecimal().movePointRight(2).longValueExact() }.getOrNull()?.takeIf{it>=0}
    val label=dto.deviceTypeLabel.ifBlank{"用水"}
    return LedgerItem(d,dto.consumeDate,dto.description.ifBlank{label},label,cents,
        when{unpaid->"待支付";verified->"已结算";else->"消费记录"},dto.orderNo?.takeIf{it.isNotBlank()}?:dto.orderId,pending=unpaid,water=bill)
}
internal data class LedgerBucket(val span:Span, val bar:MorphBar)
internal fun ledgerBuckets(range:Span, entries:List<LedgerItem>, groups:List<String>, quick:Boolean=false, covers:(Span)->Boolean):List<LedgerBucket> {
    val byDate=entries.groupBy{it.date}
    val months=range.days>100
    val years=range.days>1100
    val weekly=range.days in 46..100
    val result=mutableListOf<LedgerBucket>()
    var d=range.start
    while(d<=range.end) {
        // Retain seven stable slots across 7/30/90-day switches, including remainder days.
        val compact=quick && range.days in listOf(7L,30L,90L)
        val end=minOf(range.end, when {
            compact->range.start.plusDays(range.days*(result.size+1)/7-1)
            years->d.plusYears((range.end.year-range.start.year+100L)/100L).minusDays(1)
            months->d.withDayOfMonth(d.lengthOfMonth())
            weekly->d.plusDays(6)
            else->d
        })
        val span=Span(d,end)
        val rows=if(end==d) byDate[d].orEmpty() else entries.filter{it.date in span}
        val amounts=if(!covers(span) || rows.any{it.cents==null}) emptyList() else {
            val sums=LongArray(groups.size.coerceAtLeast(1))
            rows.forEach{e->
                val index=groups.indexOf(e.category).takeIf{it>=0} ?: sums.lastIndex
                sums[index]+=e.cents ?: 0
            }
            sums.toList()
        }
        val label=when{
            compact && range.days==30L->end.dayOfMonth.toString()
            compact && range.days==90L->"${end.monthValue}/${end.dayOfMonth}"
            years->d.year.toString()
            months->"${d.monthValue}月"
            range.days==7L->"一二三四五六日"[d.dayOfWeek.value-1].toString()
            else->"${d.monthValue}/${d.dayOfMonth}"
        }
        result+=LedgerBucket(span,MorphBar(label,span.caption(),amounts))
        d=end.plusDays(1)
    }
    return result
}

internal data class WindHistory(val rows:List<LedgerItem>,val exhausted:Boolean,val oldest:LocalDate?) {
    fun covers(span:Span)=exhausted || (oldest?.let{it<span.start}==true)
}

/** Use the host's existing read-only order list and its active account. No credentials are copied. */
internal object WindOrders {
    private fun Any.call(name:String):Any? = javaClass.getMethod(name).invoke(this)
    private fun owner():String {
        val constants=Class.forName("com.nebula.constants.Constants")
        val active=requireNotNull(constants.getField("e").get(null))
        val account=requireNotNull(active.call("getCURRENT_USER"))
        val id=account.javaClass.getField("id").get(account)?.toString().orEmpty()
        val preferences=Class.forName("com.nebula.utils.data.Preferences").getField("b").get(null)?.call("getInstance")
        check(id.isNotBlank() && id!="0" && id==preferences?.call("getUserId")?.toString())
        return id
    }
    fun read(pages:Int):WindHistory {
        val id=owner()
        val api=Class.forName("com.nebula.http.HttpApiService")
        val types=Array(4){String::class.java}
        val method=Class.forName("com.nebula.http.HttpManage").getMethod("a",Class::class.java,
            String::class.java,types.javaClass,Array<Any>::class.java)
        val entries=linkedMapOf<String,LedgerItem>()
        var oldest:LocalDate?=null
        var complete=false
        var valid=true
        var previous:Long?=null
        for(page in 1..pages) {
            check(owner()==id)
            val query=method.invoke(null,api,"getOrderList",types,arrayOf<Any>(id,"0",page.toString(),"20"))
            val response=requireNotNull(query?.call("toBlocking")?.call("first"))
            val orders=response.javaClass.getField("data").get(response) as? List<*> ?: error("无订单数据")
            check(owner()==id)
            for(row in orders.filterNotNull()) {
                val millis=(row.call("getCreateTime") as Long).let{if(it<100000000000L) it*1000 else it}
                if(millis<=0 || (previous?.let{millis>it}==true)) valid=false
                previous=millis
                val time=Instant.ofEpochMilli(millis).atZone(zone)
                oldest=time.toLocalDate()
                if(row.call("getDeviceType") !in listOf(3,4,9)) continue
                check(row.call("getUserId")?.toString()==id)
                val key=row.call("getId")?.toString().orEmpty()
                if(key.isBlank() || key in entries){valid=false;continue}
                val state=row.call("getStatus") as Int
                val status=when(state){
                    0->"无效订单";1->"未支付";2->"支付失败";5->"已完成";8->"已退款"
                    9->"订单超时";10->"支付超时";11->"已取消";else->"查看订单状态"
                }
                val paid=row.call("getSpend")?.toString()?.toBigDecimalOrNull()?.let{runCatching{it.longValueExact()}.getOrNull()}?.takeIf{it>=0}
                val name=row.call("getBaseName")?.toString().orEmpty().ifBlank{"吹风机"}
                entries[key]=LedgerItem(time.toLocalDate(),time.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
                    name,name,paid,status,row.call("getOrderNo")?.toString().orEmpty().ifBlank{key},counted=state==5,pending=state==1)
            }
            val total=response.javaClass.getField("totalPages").get(response)?.toString()?.toIntOrNull()
            complete=if(total!=null && total>0) page>=total else orders.size<20
            if(complete || orders.isEmpty()) break
        }
        check(owner()==id)
        return WindHistory(entries.values.toList(),complete && valid,oldest.takeIf{valid})
    }
}
