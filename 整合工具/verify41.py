"""Offline checks for the merged campus app and the embedded Android module."""
from pathlib import Path
from zipfile import ZipFile
from io import BytesIO
from android_xml import Xml
from android_table import Table
import sys

def verify(artifact, original):
    with ZipFile(artifact) as apk, ZipFile(original) as old, ZipFile(BytesIO(apk.read('assets/suli-shower.apk'))) as module:
        for package in (apk,module):
            assert package.testzip() is None
            for n in package.namelist():
                if n.endswith(('.arsc','.dex','.xml','.html','.json','.md')):
                    data=package.read(n)
                    assert all('宿里'.encode(enc) not in data for enc in ('utf8','utf-16-le')),n
            doc=Xml(package.read('AndroidManifest.xml'))
            assert doc.root.get('versionCode')[6]==450
            assert doc.string(doc.root.get('versionName')[6])=='4.5.0'
        old_table=Table(old.read('resources.arsc'))
        table=Table(apk.read('resources.arsc'))
        for key,resource in old_table.names.items():
            assert table.names[key].rid==resource.rid,key
        for n in ('classes.dex','classes2.dex','classes3.dex'):
            assert apk.read(n)==old.read(n),n
        doc=Xml(apk.read('AndroidManifest.xml'))
        assert doc.string(doc.root.get('package',None)[6])=='com.google.android.apps.maps'
        for name in ('Solu校园','android.intent.action.BOOT_COMPLETED','android.intent.action.MY_PACKAGE_REPLACED',
                     'android.permission.SCHEDULE_EXACT_ALARM','android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED',
                     'com.nebula.suli.SchoolReceiver','com.nebula.suli.LaundryReceiver','com.nebula.suli.LaundryNoticeListener',
                     'com.eg.android.AlipayGphone','com.midea.vm.washer',
                     'android.permission.BIND_NOTIFICATION_LISTENER_SERVICE'):
            assert name in doc.pool.names,name
        assert len([x for x in doc.pool.names if x.startswith('Solu校园 · ')])>=4
        for path in table.variants['mipmap','ic_launcher']:
            assert any(apk.read(path)==module.read(item) for item in module.namelist() if item.endswith('/ic_launcher.png')),path
        assert apk.read('res/drawable/nebula_ui_dryer_badge.xml')==module.read('res/drawable/zz_solu_wind.xml')
        assert apk.read('assets/solu-service-extra.webp')==module.read('assets/solu-service-extra.webp')
        for key in ('icon_chuifengji','icon_chuifengji_normal','icon_rchui'):
            assert table.variants['drawable',key]==table.variants['drawable','nebula_ui_dryer_badge']
        for screen in ('activity_device_list','adapter_devices','activity_blower_mode','adapter_mode_list','layout_pay_mode',
                       'activity_input','activity_zxing','activity_chose_mode','adapter_order_item','activity_order_details'):
            for path in table.variants['layout',screen]:
                first,second=old.read(path),apk.read(path)
                assert first!=second,screen
                signature=lambda raw:[(v.name(),v.id_value()) for v in Xml(raw).nodes.values()]
                before,after=signature(first),signature(second)
                if screen=='layout_pay_mode':
                    variants={'Amount':'TextView','Wallet':'LinearLayout','Alipay':'RelativeLayout','Confirm':'Button'}
                    after=[(variants[name.split('$')[-1]] if name.startswith('com.nebula.suli.DryerPayUi$') else name,id_) for name,id_ in after]
                    doc=Xml(second,names=table.names)
                    assert doc.node('wechat_pay_layout').get('visibility')[6]==2
                    assert doc.node('ali_pay_layout').get('layout_constraintTop_toBottomOf','http://schemas.android.com/apk/res-auto')[6]==table.names['id','account_pay_layout'].rid
                    assert doc.node("pay_btn").name().endswith("$Confirm")
                    assert doc.node('money').name().endswith('$Amount')
                    assert doc.node('ali_pay_layout').name().endswith('$Alipay')
                    assert doc.node('account_pay_layout').name().endswith('$Wallet')
                if screen=='adapter_devices':
                    icon_node=Xml(second,names=table.names).node('icon')
                    assert icon_node.get('tint') is None
                    assert icon_node.get('tint','http://schemas.android.com/apk/res-auto') is None
                assert before==after,screen
        bridge_dex=b''.join(apk.read(n) for n in apk.namelist() if n.endswith('.dex') and n not in ('classes.dex','classes2.dex','classes3.dex'))
        for cls in ('DryerPayUi$Amount','DryerPayUi$Wallet','DryerPayUi$Alipay','DryerPayUi$Confirm','DryerOpen','WarmDryerUi','SchoolReceiver','LaundryReceiver','LaundryNoticeListener'):
            assert cls.encode() in bridge_dex,cls
        assert b'toBlocking' not in bridge_dex,'DryerOpen must stay async without Rx toBlocking'
        dex=b''.join(module.read(n) for n in module.namelist() if n.endswith('.dex'))
        for text in ('AuthorInfoKt','Holy','WishDockKt','HomeSettingsKt','LessonReminderKt',
                     'CourseAlarmReceiver','setExactAndAllowWhileIdle','DISMISS_LESSON','DryerAppearance','BillCenterKt',
                     'LaundryScreenKt','LaundryIsland','LaundryNoticeBridge','UjingQrParser'):
            assert text.encode() in dex,text
        print('PASS: verified host and module, label, launcher, 10 dryer layouts, payment view IDs, notification receivers, author, dock and course scheduling')
if __name__=='__main__':
    verify(Path(sys.argv[1]),Path(sys.argv[2]))
