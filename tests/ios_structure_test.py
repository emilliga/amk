"""Structural/syntax checks only. These do not replace an Xcode build or XCTest."""
import json,pathlib,plistlib,sys,xml.etree.ElementTree as ET
from openstep_parser import OpenStepDecoder
from tree_sitter import Language,Parser
import tree_sitter_swift
root=pathlib.Path(__file__).resolve().parents[1]
parser=Parser(Language(tree_sitter_swift.language()))
errors=[]
for file in (root/'ios').rglob('*.swift'):
    source=file.read_bytes();tree=parser.parse(source)
    def visit(node):
        if node.type=='ERROR' or node.is_missing:errors.append(f'{file.relative_to(root)}:{node.start_point[0]+1}: {node.type}')
        for child in node.children:visit(child)
    visit(tree.root_node)
assert not errors,'\n'.join(errors)
with (root/'ios/AMK.xcodeproj/project.pbxproj').open(encoding='utf-8') as file:project=OpenStepDecoder.ParseFromFile(file)
objects=project['objects']
targets=[item for item in objects.values() if item.get('isa')=='PBXNativeTarget']
assert {item['name'] for item in targets}=={'AMK','AMKKeyboard','AMKCoreTests','AMKSetupUITests'}
def target_files(name, phase):
    target = next(item for item in targets if item['name'] == name)
    return {objects[objects[build]['fileRef']]['path'] for pid in target['buildPhases']
            if objects[pid]['isa'] == phase for build in objects[pid]['files']}
keyboard_sources = target_files('AMKKeyboard', 'PBXSourcesBuildPhase')
assert {'Keyboard/EmojiPicker.swift', 'Shared/EditingState.swift', 'Shared/EmojiCatalog.swift', 'Shared/ConversationLexicon.swift'} <= keyboard_sources
keyboard_resources = target_files('AMKKeyboard', 'PBXResourcesBuildPhase')
assert {'../assets/language-packs.json','../assets/pack-schema.sql','../assets/fonts/NotoSansEgyptianHieroglyphs-Regular.ttf'} <= keyboard_resources
assert not any('gzpart' in path for path in keyboard_resources)
for name in ['AMK', 'AMKKeyboard']:
    assert {'../res/drawable-nodpi/google_translate_color.png', '../res/drawable-nodpi/google_translate_white.png'} <= target_files(name, 'PBXResourcesBuildPhase')
assert {'../assets/emoji-grid.json', '../assets/emoji-search.txt', '../assets/conversation-core.json', '../assets/privacy-policy.txt'} <= keyboard_resources
# The 3.8 MB keyword catalog is Android-only; decoding it in the extension crossed the iOS memory limit.
assert '../assets/emoji-catalog.json' not in keyboard_resources
assert {'../assets/emoji-grid.json', '../assets/emoji-search.txt'} <= target_files('AMKCoreTests', 'PBXResourcesBuildPhase')
assert '../assets/conversation-core.json' in target_files('AMKCoreTests', 'PBXResourcesBuildPhase')
for target, path, expected in [
    ('AMK', 'App/PrivacyInfo.xcprivacy', {'NSPrivacyAccessedAPICategorySystemBootTime': ['35F9.1'], 'NSPrivacyAccessedAPICategoryUserDefaults': ['CA92.1','1C8F.1'], 'NSPrivacyAccessedAPICategoryDiskSpace': ['E174.1']}),
    ('AMKKeyboard', 'Keyboard/PrivacyInfo.xcprivacy', {
        'NSPrivacyAccessedAPICategoryUserDefaults': ['CA92.1','1C8F.1'],
        'NSPrivacyAccessedAPICategorySystemBootTime': ['35F9.1'],
        'NSPrivacyAccessedAPICategoryDiskSpace': ['E174.1'],
    }),
]:
    assert path in target_files(target, 'PBXResourcesBuildPhase'), (target, path)
    manifest = plistlib.loads((root/'ios'/path).read_bytes())
    assert manifest['NSPrivacyTracking'] is False
    collected = manifest['NSPrivacyCollectedDataTypes']
    assert {entry['NSPrivacyCollectedDataType'] for entry in collected} == {
        'NSPrivacyCollectedDataTypeUserID', 'NSPrivacyCollectedDataTypeOtherUsageData',
    }
    for entry in collected:
        assert entry['NSPrivacyCollectedDataTypeLinked'] is True
        assert entry['NSPrivacyCollectedDataTypeTracking'] is False
        assert entry['NSPrivacyCollectedDataTypePurposes'] == ['NSPrivacyCollectedDataTypePurposeAppFunctionality']
    assert {item['NSPrivacyAccessedAPIType']: item['NSPrivacyAccessedAPITypeReasons']
            for item in manifest['NSPrivacyAccessedAPITypes']} == expected
emoji = json.loads((root/'assets/emoji-catalog.json').read_text(encoding='utf-8'))
assert len(emoji) == 9 and sum(map(len, emoji)) == 3773
assert len({entry['value'] for group in emoji for entry in group}) == 3773
assert all(entry['label'] for group in emoji for entry in group)
for source in ['ios/Shared/KeyboardAppearance.swift', 'src/com/emili/adaptivekeyboard/AdaptiveIme.java']:
    assert '"-","_","="' in (root/source).read_text(encoding='utf-8'), source
for item in objects.values():
    if item.get('isa')=='PBXFileReference' and item.get('sourceTree')=='SOURCE_ROOT':
        assert (root/'ios'/item['path']).exists(),item['path']
for item in objects.values():
    if item.get('isa')=='PBXBuildFile':assert item['fileRef'] in objects
extension=plistlib.loads((root/'ios/Keyboard/Info.plist').read_bytes())
import re
assert re.fullmatch(r'\d+\.\d+\.\d+',extension['CFBundleShortVersionString'])
assert extension['CFBundleVersion']=='$(CURRENT_PROJECT_VERSION)'
attributes=extension['NSExtension']['NSExtensionAttributes']
assert attributes['RequestsOpenAccess'] is True
assert extension['NSExtension']['NSExtensionPointIdentifier']=='com.apple.keyboard-service'
app = plistlib.loads((root/'ios/App/Info.plist').read_bytes())
scenes = app['UIApplicationSceneManifest']
assert scenes['UIApplicationSupportsMultipleScenes'] is False
[window_scene] = scenes['UISceneConfigurations']['UIWindowSceneSessionRoleApplication']
assert window_scene['UISceneConfigurationName'] == 'AMK'
assert window_scene['UISceneClassName'] == 'UIWindowScene'
assert window_scene['UISceneDelegateClassName'] == '$(PRODUCT_MODULE_NAME).AMKWindowSceneDelegate'
assert 'UIApplicationSceneManifest' not in extension
ET.parse(root/'ios/AMK.xcodeproj/xcshareddata/xcschemes/AMK.xcscheme')
icon=json.loads((root/'ios/App/Assets.xcassets/AppIcon.appiconset/Contents.json').read_text())
assert icon['images'][0]['filename']=='icon-1024.png'
print(json.dumps({'swift_files':len(list((root/'ios').rglob('*.swift'))),'syntax':'passed','project_targets':len(targets),'plist_and_scheme':'passed','full_access_requested':True,'note':'Not compiled or run in Xcode'}))
