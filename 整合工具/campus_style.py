"""Solu campus host presentation. Change view styles without modifying transaction bindings."""
from android_xml import Xml,build_catalog,ANDROID,AUTO
from android_table import Table,NONE

INK=0xff0d1017
TEXT=0xff5f6675
BLUE=0xff0b5be4
SOFT=0xffe4ecfd
WHITE=0xffffffff
COLORS={
    0xff37170e:INK,0xff705041:TEXT,0xffaa7459:TEXT,0xffc54a0a:BLUE,0xffcf4700:BLUE,
    0xffdb5410:BLUE,0xffd95518:BLUE,0xffff973b:0xff4488fa,0xffcdab52:BLUE,
    0xffffefe0:WHITE,0xfffff5ea:0xffdde5fb,0xffffe9d3:0xfff3f6fe,
    0xffffa153:0xff327aff,0xfff27524:BLUE,0xffff731a:0xff0846b8,
    0xffffab66:0xffbdd3ff,0xfffffaf4:WHITE,0xfffff3e8:WHITE,0xfffff6ee:0xfff3f6fe,
    0xffffe3cc:0xffdde5fb,0xffffdebf:0xffd1dffc,0xfffff9f3:WHITE,0xfffff8f0:WHITE,
    0xfffff4e9:0xfff3f6fe,0xffffe8d0:SOFT,0xffffd0a6:0xffd3e0fc,
    0xffffdec0:SOFT,0xffffc398:0xffb4cdff,0xff795849:TEXT,0xffffa748:0xff327aff,0xffe75604:BLUE,
}
for key in 'd2aa dcb9 f3e5 f0e2 d8b5 ead7 d1a8 dbb8 e5cb c69e e8d4 eede e0c2 e5cd ead8 d8b2 f2e5'.split():
    COLORS[0xffff0000+int(key,16)]=SOFT
for color in (0x50ffbc83,0x98ffd0a4,0x24864319,0x20c54a0a,0x18cf5719,0x1cc54a0a,0x21c54a0a):
    COLORS[color]=(color&0xff000000)|(BLUE&0xffffff)
LAYOUTS=set("""activity_splash activity_splash_test activity_account activity_account_detail activity_account_recharge_result activity_blower_mode
activity_chose_mode activity_collection activity_device_list activity_input activity_list activity_login activity_main2
activity_message activity_order_details activity_order_details_backup activity_pay_result activity_pay_success
activity_register activity_score_pay activity_setting activity_user_setting activity_zxing activity_zxing_backup
adapter_area adapter_devices adapter_devices_backup adapter_devices_point adapter_mode_list adapter_nopay
adapter_nopay_backup adapter_order_item adapter_use fragment_mine layout_logout_popupwindow layout_pay_mode
layout_title_bar layout_title_bar_blue layout_zxing""".split())
W='@drawable/nebula_ui_'

def decorate(doc,n,ids):
    if n in ('activity_device_list','activity_blower_mode','activity_input','activity_chose_mode'):
        doc.root.set('background',W+'canvas')
    for e in doc.nodes.values():
        key=ids.get(e.id_value())
        def setview(**attrs):
            for k,value in attrs.items():e.set(k,value)
        if n in ('activity_splash','activity_splash_test') and key in ('image','splash_bg','splash_logo'):
            setview(src='@mipmap/ic_launcher',background='#ff0b5be4')
            if e.get('scaleType') is not None: e.set('scaleType',3)
        if n=='activity_device_list':
            if key=='device_list_container':setview(background=W+'white_card',paddingBottom='12dp')
            if key=='address_low':setview(textSize='16sp',textColor='#ff0d1017')
        if n in ('adapter_devices','adapter_devices_backup'):
            if e==doc.root:setview(background=W+'white_card',minHeight='88dp',elevation='1dp')
            if key=='laundry_address':setview(textSize='14sp',textColor='#ff2a2f3a')
            if key=='icon':
                e.delete('tint')
                e.delete('tint',AUTO)
                setview(src=W+'dryer_badge',background='@null',padding='0dp',layout_width='40dp',layout_height='40dp')
            if key=='use':setview(background=W+'primary',minHeight='40dp',textSize='13sp',textColor='#ffffffff')
        if key in ('mode_img','view_bg') and n in ('adapter_mode_list','activity_blower_mode'):
            e.delete('tint')
            e.delete('tint',AUTO)
        if n=='activity_chose_mode':
            if key=='chose_mode_container':setview(background=W+'white_card')
            if key=='activity_choose_mode_location_icon':setview(src=W+'pin')
            if key=='immediately':setview(background=W+'secondary',textColor='#ff0b5be4',minHeight='48dp')
            if key=='reservation':setview(background=W+'primary',textColor='#ffffffff',minHeight='48dp')
        if n=='adapter_order_item':
            if key=='ivToRight':setview(src=W+'chevron')
            if key=='tvTitle':setview(textColor='#ff0b5be4')
        if n=='activity_blower_mode':
            if key=='activity_blower_order_container':setview(background=W+'white_card',minHeight='96dp')
            if key=='ctitle':setview(textSize='21sp',textColor='#ff0d1017')
            if key=='view_bg':setview(src=W+'dryer_badge',layout_width='74dp',layout_height='74dp',layout_marginTop='16dp')
            if key=='mLaundryAddress':setview(textSize='14sp')
            if key=='activity_list_title':setview(textSize='18sp',layout_marginTop='14dp',layout_marginStart='20dp')
            if key in ('activity_blower_order','reservation'):setview(minHeight='52dp',layout_marginBottom='18dp')
        if n=='adapter_mode_list':
            if key=='mode_layout':setview(minHeight='82dp',layout_marginTop='6dp',layout_marginBottom='6dp',elevation='1dp')
            if key=='mode_img':setview(src=W+'dryer_badge')
            if key=='mode_money':setview(textSize='16sp',textColor='#ff0b5be4')
            if key=='mode_tip':setview(textSize='13sp')
        if n=='layout_pay_mode':
            if e==doc.root:setview(background=W+'payment_sheet',paddingBottom='12dp')
            if key=='title':setview(textSize='19sp')
            if key=='close':setview(src=W+'close_white',layout_width='42dp',layout_height='42dp',padding='10dp')
            if key=='money':
                e.subclass('com.nebula.suli.DryerPayUi$Amount')
                setview(textSize='31sp',textColor='#ff0b5be4')
            if key=='account_pay_layout':e.subclass('com.nebula.suli.DryerPayUi$Wallet')
            if key=='wechat_pay_layout':
                # The host still binds its child ImageView. GONE preserves only that binding.
                setview(visibility=2,layout_height='0dp',minHeight='0dp',layout_marginTop='0dp')
            if key=='ali_pay_layout':
                e.subclass('com.nebula.suli.DryerPayUi$Alipay')
                e.set('layout_constraintTop_toBottomOf','@id/account_pay_layout',AUTO)
                setview(layout_marginTop='10dp')
            if key in ('account_pay_layout','ali_pay_layout'):
                setview(background=W+'row',minHeight='54dp',layout_marginStart='16dp',layout_marginEnd='16dp')
            if key=='pay_btn':
                e.subclass('com.nebula.suli.DryerPayUi$Confirm')
                setview(minHeight='52dp',textSize='17sp')
            if key=='pay_tip':setview(background=W+'cool_card',textSize='13sp')
        if n in ('activity_zxing','activity_zxing_backup','layout_zxing'):
            if key in ('zxing_flash','input_device_code','zxing_back'):
                setview(background=W+'cool_card',layout_width='48dp',layout_height='48dp',padding='12dp')
            if key=='zxing_back':setview(layout_marginStart='16dp',layout_marginTop='12dp')
        if n=='activity_input':
            if key=='activity_input_back':setview(src=W+'back_white',layout_width='44dp',layout_height='44dp',padding='11dp')
            if key=='number':setview(background=W+'field',minHeight='58dp',textSize='17sp',textColor='#ff0d1017',textColorHint='#ff5f6675')
            if key=='sure':setview(background=W+'primary',minHeight='54dp',textSize='17sp',textColor='#ffffffff')
        if key=='finish' and n=='activity_device_list':setview(src=W+'back_white')

def host_styles(host):
    table=Table(host.read('resources.arsc'))
    attributes=build_catalog(host)
    ids={r.rid:key for (kind,key),r in table.names.items() if kind=='id'}
    output={}
    for (kind,n),paths in table.variants.items():
        if not ((kind=='layout' and n in LAYOUTS) or (kind=='drawable' and n.startswith('nebula_ui_'))):continue
        for path in paths:
            if not path.endswith('.xml'):continue
            doc=Xml(host.read(path),attributes,table.names)
            if kind=='layout':decorate(doc,n,ids)
            for e in doc.nodes.values():
                for a in e.attrs:
                    if 28<=a[5]<=31 and a[6] in COLORS:
                        a[2]=NONE
                        a[6]=COLORS[a[6]]
                        e.edited=True
            if any(el.edited for el in doc.nodes.values()):
                data=doc.build()
                check=Xml(data)
                assert [el.id_value() for el in check.nodes.values()]==[el.id_value() for el in doc.nodes.values()]
                output[path]=data
    return output
