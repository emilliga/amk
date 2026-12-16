"""Deterministically create an Xcode project; requires no XcodeGen dependency."""
import json,pathlib,plistlib,hashlib
root=pathlib.Path(__file__).resolve().parents[1]/'ios'
objects={}
def ident(name):return hashlib.sha256(name.encode()).hexdigest()[:24].upper()
def q(value):return json.dumps(value)
def obj(name,content):objects[ident(name)]=content;return ident(name)
def reference(path,kind,tree='SOURCE_ROOT'):
    return obj('file:'+path,f'isa = PBXFileReference; lastKnownFileType = {kind}; path = {q(path)}; sourceTree = {tree};')
def phase(name,isa,files,extra=''):
    builds=[obj('build:'+name+':'+f,f'isa = PBXBuildFile; fileRef = {f};') for f in files]
    return obj(name,f'isa = {isa}; buildActionMask = 2147483647; files = ({",".join(builds)}); runOnlyForDeploymentPostprocessing = 0; {extra}')
shared=['Shared/JapaneseInput.swift','Shared/OwlTargets.swift','Shared/Devanagari.swift','Shared/SpellingBeforeFold.swift','Shared/WordErase.swift','Shared/OwlButton.swift','Shared/Disclosure.swift','Shared/HanText.swift','Shared/ThaiText.swift','Shared/HangulInput.swift','Shared/Bengali.swift','Shared/LanguageMenu.swift','Shared/OriginEditions.swift','Shared/OriginOrder.swift','Shared/SensitiveTerms.swift','Shared/ChineseInput.swift','Shared/ChinesePairs.swift','Shared/ArabicClitics.swift','Shared/Telex.swift','Shared/RGBBrightness.swift','Shared/OnlineWordNotes.swift','Shared/KeyboardTranslation.swift','Shared/WordDetailsPresentation.swift','Shared/KeyboardTouchSurface.swift','Shared/DictionaryLocalization.swift','Shared/KeyboardDocumentIdentity.swift','Shared/KeyboardAppearance.swift','Shared/EmojiCatalog.swift','Shared/EditingState.swift','Shared/ConversationLexicon.swift','Shared/DeviceText.swift','Shared/AMKCore.swift','Shared/AMKPreferences.swift','Shared/OfflineDictionary.swift','Shared/LanguageDetector.swift','Shared/TypoSuggestions.swift','Shared/WordLearner.swift','Shared/MeaningText.swift','Shared/LanguagePacks.swift']
app=[reference(p,'sourcecode.swift') for p in ['App/AppDelegate.swift','Shared/AppStoreUpdate.swift','Shared/Devanagari.swift','Shared/SpellingBeforeFold.swift','Shared/JapaneseInput.swift','Shared/CompletionTiming.swift','Shared/TutorialTimeline.swift','Shared/OwlTargets.swift','Shared/SensitiveTerms.swift','Shared/RGBBrightness.swift','App/KeyboardTutorialController.swift','App/FavoritesController.swift','Shared/DictionaryLocalization.swift','Shared/KeyboardTranslation.swift','App/CompletionView.swift','Shared/KeyboardSettingsController.swift','Shared/KeyboardAppearance.swift','Shared/AMKPreferences.swift','Shared/WordLearner.swift','Shared/LanguagePacks.swift','Shared/DeviceText.swift','Shared/AMKCore.swift','Shared/EmojiCatalog.swift','Shared/ChineseInput.swift','Shared/ChinesePairs.swift','Shared/ArabicClitics.swift','Shared/Telex.swift','Shared/OwlButton.swift','Shared/LanguageDetector.swift','Shared/Disclosure.swift','Shared/HanText.swift','Shared/ThaiText.swift','Shared/HangulInput.swift','Shared/Bengali.swift','Shared/LanguageMenu.swift']]
keyboard=[reference('Keyboard/KeyboardViewController.swift','sourcecode.swift'),reference('Keyboard/EmojiPicker.swift','sourcecode.swift'),reference('Shared/KeyboardSettingsController.swift','sourcecode.swift')]+[reference(p,'sourcecode.swift') for p in shared]
tests=[reference(p,'sourcecode.swift') for p in ['Tests/AMKCoreTests.swift','Shared/AppStoreUpdate.swift','Shared/Devanagari.swift','Shared/SpellingBeforeFold.swift','Shared/WordErase.swift','Shared/OwlButton.swift','Shared/Disclosure.swift','Shared/JapaneseInput.swift','Shared/CompletionTiming.swift','Shared/TutorialTimeline.swift','Shared/HanText.swift','Shared/ThaiText.swift','Shared/HangulInput.swift','Shared/Bengali.swift','Shared/LanguageMenu.swift','Shared/OriginEditions.swift','Shared/OwlTargets.swift','Shared/OriginOrder.swift','Shared/SensitiveTerms.swift','Shared/ChineseInput.swift','Shared/ChinesePairs.swift','Shared/ArabicClitics.swift','Shared/Telex.swift','Shared/RGBBrightness.swift','Shared/OnlineWordNotes.swift','Shared/WordDetailsPresentation.swift','Shared/KeyboardTouchSurface.swift','Shared/DictionaryLocalization.swift','Shared/KeyboardTranslation.swift','Shared/KeyboardDocumentIdentity.swift','Shared/AMKCore.swift','Shared/EditingState.swift','Shared/EmojiCatalog.swift','Shared/ConversationLexicon.swift','Shared/AMKPreferences.swift','Shared/DeviceText.swift','Shared/OfflineDictionary.swift','Shared/LanguageDetector.swift','Shared/TypoSuggestions.swift','Shared/WordLearner.swift','Shared/MeaningText.swift','Shared/LanguagePacks.swift','Shared/KeyboardAppearance.swift']]
uitests=[reference('UITests/AMKSetupUITests.swift','sourcecode.swift')]
assets=reference('App/Assets.xcassets','folder.assetcatalog')
locale_assets=[reference('../assets/'+name,'text.json') for name in ['bundled-dictionary-ios.json','ui-localizations.json','origins-localized.json','contractions.json','conversation-core.json','starter-vocabulary.json','privacy-policy.txt','emoji-grid.json','emoji-search.txt','bundled-origins.tsv','chinese-pairs.tsv']]
database=reference('../assets/language-packs.json','text.json')
pack_schema=reference('../assets/pack-schema.sql','text')
glyph_font=reference('../assets/fonts/NotoSansEgyptianHieroglyphs-Regular.ttf','file')
google_badge=reference('../res/drawable-nodpi/google_translate_color.png','image.png')
google_badge_white=reference('../res/drawable-nodpi/google_translate_white.png','image.png')
data_parts=[]
licenses=reference('../assets/licenses','folder')
products={}
for name,typ,suffix in [('AMK','wrapper.application','app'),('AMKKeyboard','wrapper.app-extension','appex'),('AMKCoreTests','wrapper.cfbundle','xctest'),('AMKSetupUITests','wrapper.cfbundle','xctest')]:
    products[name]=obj('product:'+name,f'isa = PBXFileReference; explicitFileType = {typ}; includeInIndex = 0; path = {q(name+"."+suffix)}; sourceTree = BUILT_PRODUCTS_DIR;')
def configlist(name,settings):
    values=[]
    for mode in ['Debug','Release']:
        config=dict(settings)
        config['SWIFT_OPTIMIZATION_LEVEL']='-Onone' if mode=='Debug' else '-O'
        values.append(obj('configuration:'+name+mode,'isa = XCBuildConfiguration; buildSettings = {'+''.join(k+' = '+q(v)+';' for k,v in config.items())+'}; name = '+mode+';'))
    return obj('configuration-list:'+name,'isa = XCConfigurationList; buildConfigurations = ('+','.join(values)+'); defaultConfigurationIsVisible = 0; defaultConfigurationName = Release;')
projectid=ident('project')
proxy=obj('extension-proxy',f'isa = PBXContainerItemProxy; containerPortal = {projectid}; proxyType = 1; remoteGlobalIDString = {ident("target:AMKKeyboard")}; remoteInfo = AMKKeyboard;')
dependency=obj('extension-dependency',f'isa = PBXTargetDependency; target = {ident("target:AMKKeyboard")}; targetProxy = {proxy};')
embedfile=obj('embed-extension-file',f'isa = PBXBuildFile; fileRef = {products["AMKKeyboard"]}; settings = {{ ATTRIBUTES = (RemoveHeadersOnCopy,); }};')
embed=obj('embed-extension',f'isa = PBXCopyFilesBuildPhase; buildActionMask = 2147483647; dstPath = ""; dstSubfolderSpec = 13; files = ({embedfile}); name = "Embed App Extensions"; runOnlyForDeploymentPostprocessing = 0;')
targetids=[]
for name,source,resources,producttype in [
    ('AMK',app,[database,pack_schema,assets,licenses,glyph_font,google_badge,google_badge_white,reference('App/PrivacyInfo.xcprivacy','text.xml'),*locale_assets],'com.apple.product-type.application'),
    ('AMKKeyboard',keyboard,[database,pack_schema,*data_parts,licenses,glyph_font,google_badge,google_badge_white,reference('Keyboard/PrivacyInfo.xcprivacy','text.xml'),*locale_assets],'com.apple.product-type.app-extension'),
    ('AMKCoreTests',tests,[database,pack_schema,*locale_assets],'com.apple.product-type.bundle.unit-test'),
    ('AMKSetupUITests',uitests,[],'com.apple.product-type.bundle.ui-testing')]:
    config={'PRODUCT_NAME':'$(TARGET_NAME)','PRODUCT_BUNDLE_IDENTIFIER':'com.emili.amk'+('.keyboard' if name=='AMKKeyboard' else '.coretests' if name=='AMKCoreTests' else '.uitests' if name=='AMKSetupUITests' else ''),
            'SWIFT_VERSION':'5.0','IPHONEOS_DEPLOYMENT_TARGET':'16.0','SDKROOT':'iphoneos','TARGETED_DEVICE_FAMILY':'1,2',
            'CODE_SIGN_STYLE':'Automatic','CURRENT_PROJECT_VERSION':'50','MARKETING_VERSION':'1.0.4',
            'SWIFT_STRICT_CONCURRENCY':'minimal','CLANG_ENABLE_MODULES':'YES','ENABLE_USER_SCRIPT_SANDBOXING':'YES',
            'SWIFT_INCLUDE_PATHS':'$(SRCROOT)/Shared/CZlib','FRAMEWORK_SEARCH_PATHS':'$(inherited) $(PLATFORM_DIR)/Developer/Library/Frameworks'}
    if name in ['AMKCoreTests','AMKSetupUITests']:config['GENERATE_INFOPLIST_FILE']='YES'
    else:config['INFOPLIST_FILE']='App/Info.plist' if name=='AMK' else 'Keyboard/Info.plist'
    if name=='AMKSetupUITests':config['TEST_TARGET_NAME']='AMK'
    if name=='AMK':config['ASSETCATALOG_COMPILER_APPICON_NAME']='AppIcon'
    if name in ['AMK','AMKKeyboard']:config['CODE_SIGN_ENTITLEMENTS']='App/AMK.entitlements' if name=='AMK' else 'Keyboard/AMKKeyboard.entitlements'
    if name=='AMKKeyboard':config['APPLICATION_EXTENSION_API_ONLY']='YES';config['SKIP_INSTALL']='YES';config['SWIFT_ACTIVE_COMPILATION_CONDITIONS']='$(inherited) AMK_KEYBOARD_EXTENSION'
    phases=[phase(name+'-sources','PBXSourcesBuildPhase',source),phase(name+'-frameworks','PBXFrameworksBuildPhase',[]),phase(name+'-resources','PBXResourcesBuildPhase',resources)]
    if name=='AMK':phases.append(embed)
    targetids.append(obj('target:'+name,f'isa = PBXNativeTarget; buildConfigurationList = {configlist(name,config)}; buildPhases = ({",".join(phases)}); buildRules = (); dependencies = ({dependency if name=="AMK" else ""}); name = {name}; productName = {name}; productReference = {products[name]}; productType = {q(producttype)};'))
productgroup=obj('products',f'isa = PBXGroup; children = ({",".join(products.values())}); name = Products; sourceTree = "<group>";')
children=sorted({*app,*keyboard,*tests,*uitests,assets,database,pack_schema,glyph_font,google_badge,google_badge_white,*data_parts,licenses,*locale_assets})
group=obj('root',f'isa = PBXGroup; children = ({",".join(children)},{productgroup}); sourceTree = "<group>";')
projectconfig=configlist('Project',{'ALWAYS_SEARCH_USER_PATHS':'NO','CLANG_ENABLE_MODULES':'YES','SWIFT_VERSION':'5.0','IPHONEOS_DEPLOYMENT_TARGET':'16.0','SDKROOT':'iphoneos'})
obj('project',f'isa = PBXProject; attributes = {{ LastUpgradeCheck = 1600; }}; buildConfigurationList = {projectconfig}; compatibilityVersion = "Xcode 14.0"; developmentRegion = en; knownRegions = (en,Base); mainGroup = {group}; productRefGroup = {productgroup}; projectDirPath = ""; projectRoot = ""; targets = ({",".join(targetids)});')
project=root/'AMK.xcodeproj';project.mkdir(exist_ok=True)
content='// !$*UTF8*$!\n{\narchiveVersion = 1;\nclasses = {};\nobjectVersion = 56;\nobjects = {\n'+''.join(f'{key} = {{{value}}};\n' for key,value in sorted(objects.items()))+'};\nrootObject = '+projectid+';\n}\n'
(project/'project.pbxproj').write_text(content,encoding='utf-8')
common={'AMKPhraseTranslationHost':'$(AMK_PHRASE_TRANSLATION_HOST)','CFBundleDevelopmentRegion':'en','CFBundleExecutable':'$(EXECUTABLE_NAME)','CFBundleIdentifier':'$(PRODUCT_BUNDLE_IDENTIFIER)',
        'CFBundleLocalizations':['en','de','es','fr','it','hu','pt','tr','ru','pl','nl','cs'],'CFBundleInfoDictionaryVersion':'6.0','CFBundleName':'$(PRODUCT_NAME)','CFBundleShortVersionString':'1.0.4','CFBundleVersion':'$(CURRENT_PROJECT_VERSION)'}
# Downloads use Apple's URLSession HTTPS; CryptoKit is used only for SHA-256 integrity hashes.
appinfo={**common,'ITSAppUsesNonExemptEncryption':False,'UIAppFonts':['NotoSansEgyptianHieroglyphs-Regular.ttf'],'CFBundlePackageType':'APPL','CFBundleDisplayName':'AMK','UILaunchScreen':{},'UISupportedInterfaceOrientations':['UIInterfaceOrientationPortrait','UIInterfaceOrientationLandscapeLeft','UIInterfaceOrientationLandscapeRight'],'UISupportedInterfaceOrientations~ipad':['UIInterfaceOrientationPortrait','UIInterfaceOrientationPortraitUpsideDown','UIInterfaceOrientationLandscapeLeft','UIInterfaceOrientationLandscapeRight']}
appinfo['UIApplicationSceneManifest'] = {
    'UIApplicationSupportsMultipleScenes': False,
    'UISceneConfigurations': {
        'UIWindowSceneSessionRoleApplication': [{
            'UISceneConfigurationName': 'AMK',
            'UISceneClassName': 'UIWindowScene',
            'UISceneDelegateClassName': '$(PRODUCT_MODULE_NAME).AMKWindowSceneDelegate',
        }],
    },
}
extensioninfo={**common,'CFBundlePackageType':'XPC!','CFBundleDisplayName':'AMK','NSExtension':{'NSExtensionPointIdentifier':'com.apple.keyboard-service','NSExtensionPrincipalClass':'$(PRODUCT_MODULE_NAME).KeyboardViewController','NSExtensionAttributes':{'IsASCIICapable':True,'PrimaryLanguage':'en-US','RequestsOpenAccess':True,'PrefersRightToLeft':False}}}
for path,data in [('App/Info.plist',appinfo),('Keyboard/Info.plist',extensioninfo)]:
    (root/path).write_bytes(plistlib.dumps(data))
scheme=project/'xcshareddata'/'xcschemes';scheme.mkdir(parents=True,exist_ok=True)
def buildable(name,suffix):
    return f'<BuildableReference BuildableIdentifier="primary" BlueprintIdentifier="{ident("target:"+name)}" BuildableName="{name}.{suffix}" BlueprintName="{name}" ReferencedContainer="container:AMK.xcodeproj"/>'
(scheme/'AMK.xcscheme').write_text(f'''<?xml version="1.0" encoding="UTF-8"?>
<Scheme LastUpgradeVersion="1600" version="1.3">
<BuildAction parallelizeBuildables="YES" buildImplicitDependencies="YES"><BuildActionEntries>
<BuildActionEntry buildForTesting="YES" buildForRunning="YES" buildForProfiling="YES" buildForArchiving="YES" buildForAnalyzing="YES">{buildable('AMK','app')}</BuildActionEntry>
<BuildActionEntry buildForTesting="YES" buildForRunning="NO" buildForProfiling="NO" buildForArchiving="NO" buildForAnalyzing="YES">{buildable('AMKCoreTests','xctest')}</BuildActionEntry>
<BuildActionEntry buildForTesting="YES" buildForRunning="NO" buildForProfiling="NO" buildForArchiving="NO" buildForAnalyzing="YES">{buildable('AMKSetupUITests','xctest')}</BuildActionEntry>
</BuildActionEntries></BuildAction>
<TestAction buildConfiguration="Debug" selectedDebuggerIdentifier="Xcode.DebuggerFoundation.Debugger.LLDB" selectedLauncherIdentifier="Xcode.IDEFoundation.Launcher.LLDB" shouldUseLaunchSchemeArgsEnv="YES"><Testables><TestableReference skipped="NO">{buildable('AMKCoreTests','xctest')}</TestableReference><TestableReference skipped="NO">{buildable('AMKSetupUITests','xctest')}</TestableReference></Testables></TestAction>
<LaunchAction buildConfiguration="Debug" selectedDebuggerIdentifier="Xcode.DebuggerFoundation.Debugger.LLDB" selectedLauncherIdentifier="Xcode.IDEFoundation.Launcher.LLDB" launchStyle="0" useCustomWorkingDirectory="NO" ignoresPersistentStateOnLaunch="NO" debugServiceExtension="internal" allowLocationSimulation="YES"><BuildableProductRunnable runnableDebuggingMode="0">{buildable('AMK','app')}</BuildableProductRunnable></LaunchAction>
<ProfileAction buildConfiguration="Release" shouldUseLaunchSchemeArgsEnv="YES" savedToolIdentifier="" useCustomWorkingDirectory="NO"><BuildableProductRunnable runnableDebuggingMode="0">{buildable('AMK','app')}</BuildableProductRunnable></ProfileAction>
<AnalyzeAction buildConfiguration="Debug"/><ArchiveAction buildConfiguration="Release" revealArchiveInOrganizer="YES"/>
</Scheme>
''',encoding='utf-8')
print('Generated iOS app, keyboard extension, and XCTest project')
