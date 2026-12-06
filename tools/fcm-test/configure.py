import json, xml.etree.ElementTree as ET
from pathlib import Path
root=Path(__file__).resolve().parents[2]
a=json.loads((root/'FCM-Test-Config/google-services.json').read_text(encoding='utf-8-sig'))
c=next(x for x in a['client'] if x['client_info']['android_client_info']['package_name']=='com.local.fcmtest')
r=ET.Element('resources')
for k,v in {'google_app_id':c['client_info']['mobilesdk_app_id'],'gcm_defaultSenderId':a['project_info']['project_number'],'google_api_key':c['api_key'][0]['current_key'],'project_id':a['project_info']['project_id']}.items():
 ET.SubElement(r,'string',name=k,translatable='false').text=v
p=root/'local-research/fcm/generated/res/values/firebase.xml';p.parent.mkdir(parents=True,exist_ok=True);ET.ElementTree(r).write(p,encoding='utf-8',xml_declaration=True)
