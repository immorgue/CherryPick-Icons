"""Validate the concrete private API contracts used by CherryPick. Static only."""
from pathlib import Path
import argparse,json,re,sys
sys.path.insert(0,str(Path(__file__).resolve().parent))
from launcher_contracts import inherited,load_apk

def verify(d):
 errors=[];groups={}
 def check(group,condition,message):
  groups.setdefault(group,True)
  if not condition:groups[group]=False;errors.append(group+': '+message)
 def field(group,owner,name,kind):
  check(group,inherited(d,owner,name,'field')==kind,owner+'.'+name+' '+kind)
 def method(group,owner,name,signature=None,declared=False):
  ms=[m for m in d.get(owner,{}).get('methods',[]) if m['name']==name] if declared else inherited(d,owner,name,'method') or []
  check(group,any(m['signature']==signature for m in ms) if signature else bool(ms),owner+'.'+name+' '+str(signature))
 p='Lcom/android/launcher3/';modern=p+'anim/iconsurfacemanager/surface/IconSurfaceRenderer;' in d
 ns=p+'anim/iconsurfacemanager/'+('surface/' if modern else '')
 for n in ['getSurfaceControl','hideSurfaceControl','resetSurfaceControl','releaseSurfaceControl']:method('live_flight',ns+'IconSurfaceProvider;',n)
 for n in ['getRecordId','reuseIconSurface','showOriginalIcon']:method('live_flight',ns+'IconSurfaceRecord;',n)
 method('live_flight',ns+('IconSurfaceRenderer;' if modern else 'IconSurfaceRecord;'),'drawViewToSurface' if modern else 'transferViewToSurface')
 # showOriginalIcon is hooked on the concrete OEM record. The handoff reads
 # an Int ID and otherwise leaves the native call/arguments untouched.
 method('surface_handoff',ns+'IconSurfaceRecord;','getRecordId','()I')
 method('surface_handoff',ns+'IconSurfaceRecord;','showOriginalIcon','('+p+'Launcher;ZZZZ)V',declared=True)
 method('folder_paging',p+'folder/FolderIcon;','isScrolling','()Z')
 method('folder_paging',p+'folder/FolderPreviewDrawable;','draw','(Landroid/graphics/Canvas;)V')
 field('folder_paging',p+'folder/FolderPreviewDrawable;','mInvalid','Z')
 for n in ['ShortcutContainer','GridRecyclerView']:check('multi_icons',p+'viewcontainer/'+n+';' in d,n)
 for name,kind in [('mRadius','F'),('mRect','Landroid/graphics/Rect;'),('attachedShortcutContainer',p+'viewcontainer/ShortcutContainer;')]:
  field('multi_icons',p+'viewcontainer/GridRecyclerView;',name,kind)
 method('multi_icons',p+'anim/floatingdrawable/IconDrawableView;','onDraw','(Landroid/graphics/Canvas;)V')
 field('multi_icons',p+'anim/floatingdrawable/IconDrawableView;','originalIconDrawable','Landroid/graphics/drawable/Drawable;')
 method('dock',p+'OplusHotseat;','onDraw','(Landroid/graphics/Canvas;)V')
 field('dock',p+'CellLayout;','mShortcutsAndWidgets','Lcom/android/launcher3/ShortcutAndWidgetContainer;')
 for n in ['setDockerBackground','setBackgroundAlphaInner']:method('dock',p+'OplusHotseat;',n)
 # hookAllMethods only sees methods declared by this class: an inherited
 # onLayout is insufficient to initialize an empty dock's visibility state.
 method('dock_visibility',p+'OplusHotseat;','onLayout','(ZIIII)V',declared=True)
 method('desktop_offsets',p+'OplusDragLayer;','onLayout','(ZIIII)V',declared=True)
 method('dock_visibility',p+'OplusHotseat;','hasVerticalHotseat','()Z')
 method('dock_visibility',p+'OplusBubbleTextView;','getIconBounds','(Landroid/graphics/Rect;)V')
 check('dock_visibility',p+'OplusDragLayer;' in d,'OplusDragLayer view for expanded dock')
 for name in ['onResume','onPause']:
  method('dock_live_transitions',p+'Launcher;',name,'()V',declared=True)
 launch_signature='(Landroid/view/View;Landroid/content/Intent;'+p+'model/data/ItemInfo;)Z'
 check('dock_live_transitions',any(m['name']=='startActivitySafely' and m['signature']==launch_signature
  for owner in ['Launcher','views/AppLauncher'] for m in d.get(p+owner+';',{}).get('methods',[])),
  'startActivitySafely launch signal')
 for name,signature in [('setProgress','(F)V'),('setState','('+p+'LauncherState;)V')]:
  method('app_drawer',p+'allapps/OplusAllAppsTransitionController;',name,signature,declared=True)
 method('widget_host',p+'card/LauncherCardView;','dispatchDraw','(Landroid/graphics/Canvas;)V')
 method('widget_host',p+'card/LauncherCardView;','getCardContentBounds','()Landroid/graphics/Rect;')
 factory=inherited(d,p+'uioverrides/states/blurdrawable/MaterialBlurAnimHelper;','mStaticWallpaperBlurFactory','field') or ''
 method('live_wallpaper',factory,'<init>','(Landroid/content/Context;Landroid/view/SurfaceControl;)V',declared=True)
 factory_methods=[m for m in d.get(factory,{}).get('methods',[]) if not m['access']&8]
 subscriptions=[]
 for m in factory_methods:
  listener=re.fullmatch(r'\((L[^;]+;)\)V',m['signature'])
  if not listener:continue
  frames=[f for f in d.get(listener[1],{}).get('methods',[])
          if f['signature'].endswith(')V') and 'Landroid/graphics/Bitmap;' in f['signature']]
  if len(frames)==1:subscriptions.append(m)
 named=[m for m in subscriptions if m['name'].startswith('add') and m['name'].endswith('Listener')]
 selected=named or [m for m in subscriptions if m['name']=='a' and any(
  other['name']=='c' and other['signature']==m['signature'] for other in subscriptions)]
 check('live_wallpaper',len(selected)==1,'unique native bitmap callback')
 if len(selected)==1:
  method('live_wallpaper',factory,'b' if selected[0]['name']=='a' else 'release','(Z)V',declared=True)
 toggle='Lcom/android/launcher/togglebar/views/'
 secondary=toggle+'ToggleToolbarSecondaryContainer;'
 toolbar=secondary if secondary in d else toggle+'ToggleStateToolbar;'
 method('customize_toolbar',toolbar,'onFinishInflate','()V',declared=True)
 feedback='Lcom/android/launcher/views/PressFeedbackButton;'
 method('customize_toolbar',feedback,'<init>','(Landroid/content/Context;Landroid/util/AttributeSet;)V',declared=True)
 # ParentBackdrop uses these stable scopes by name; the recycler base class
 # can be obfuscated (17.5) because no recycler-specific API is called.
 for n in ['folder/FolderIcon','folder/Folder','folder/OplusFolder','folder/FolderRoundImageView',
           'viewcontainer/GridRecyclerView','viewcontainer/ShortcutContainer']:
  check('folder_backdrops',p+n+';' in d,n)
 for n in ['mContentBackground','mContentAnimationBackground']:
  field('folder_backdrops',p+'folder/OplusFolder;',n,'Landroid/widget/ImageView;')
 method('folder_backdrops',p+'folder/OplusFolder;','onFinishInflate','()V',declared=True)
 method('folder_backdrops',p+'folder/FolderRoundImageView;','onDraw','(Landroid/graphics/Canvas;)V',declared=True)
 # A live GPU producer uses a compensated optical contour; the fallback
 # theme drawable can instead encode its silhouette in bitmap alpha.
 field('folder_geometry',p+'folder/big/SmoothRoundDrawable;','mPath','Landroid/graphics/Path;')
 method('folder_geometry',p+'folder/OplusPreviewBackground;','getNormalDrawable','(Landroid/content/Context;)Landroid/graphics/drawable/Drawable;')
 smooth=p+'util/SmoothRoundedManager;'
 if any(m['name']=='createIconFolderClipPath' for m in d.get(smooth,{}).get('methods',[])):
  method('folder_geometry',smooth,'createIconFolderClipPath','(Landroid/graphics/Path;Landroid/graphics/RectF;FFII)V')
  wrapper=p+'uioverrides/states/blurdrawable/GradientDrawableWrapper;'
  field('folder_geometry',wrapper,'mStrokePath','Landroid/graphics/Path;')
  method('folder_geometry',wrapper,'setCornerRadius','(F)V')
 else:
  method('folder_geometry','Lcom/android/common/util/IconUtils;','isIconRadiusRound','()Z')
  method('folder_geometry','Lcom/android/common/util/IconUtils;','isMiddle','(II)Z')
 if p+'drawable/GlassDrawable;' in d:
  field('folder_geometry',p+'drawable/GlassDrawable;','backgroundDrawable','Landroid/graphics/drawable/Drawable;')
 grid=p+'viewcontainer/GridRecyclerView;'
 clip=inherited(d,grid,'clipRoundBackground','method') or []
 if any(m['signature']=='(Landroid/graphics/Canvas;)V' for m in clip):
  method('native_grid_mask',grid,'clipRoundBackground','(Landroid/graphics/Canvas;)V')
 else:
  method('native_grid_mask',grid,'createClipSmoothRoundBitmap','()Landroid/graphics/Bitmap;')
 for n,k in [('mBgDrawable','Landroid/graphics/drawable/Drawable;'),
             ('mBgView',p+'folder/FolderRoundImageView;'),('mRadius','F')]:
  field('folder_backdrops',p+'folder/OplusPreviewBackground;',n,k)
 # The snapshot lambda's numeric suffix differs between OEM builds.
 bitmap='Lcom/oplus/basecommon/util/BitmapUtils;'
 check('snapshots',any(m['name'].startswith('convertViewToBitmapInMainExecutor$lambda$') and m['signature']=='(Ljava/lang/Runnable;IILjava/util/concurrent/CompletableFuture;Landroid/view/View;)V' and m['access']&8 for m in d.get(bitmap,{}).get('methods',[])),'snapshot recorder static signature')
 legacy='Lcom/android/launcher/layoutparam/ConfigParam;' in d
 compact='Lcom/android/common/util/LauncherLayoutUtils;' not in d
 layout='Lcom/android/common/util/'+('c' if compact else 'LauncherLayoutUtils')+';'
 helper='Ltv5;' if compact else 'Lcom/android/launcher/togglebar/LayoutSettingsHelper;'
 args='Landroid/content/Context;IIIIZZZZ'+('Ljava/util/List;' if legacy else 'Ljava/util/ArrayList;')+('ZLjava/util/HashMap;Ljava/util/ArrayList;' if compact else '')
 method('desktop_editor',layout,'arrangeDesktopLayouts' if legacy else 'c','('+args+')Ljava/util/List;')
 method('desktop_editor',layout,'clearEmptyGroupItem' if legacy else 'p','(Landroid/content/ContentResolver;II)[I' if legacy else '(IILandroid/content/ContentResolver;)[I')
 method('desktop_editor',layout,'switchCellsLayout' if legacy else ('F' if compact else 'B'),'(Landroid/content/Context;[I[IZZ[Z)Z')
 method('desktop_editor',helper,'b' if compact else 'applyLayoutSettings','(Lcom/android/launcher/Launcher;IIZ)V')
 job='Lsv5;' if compact else 'Lcom/android/launcher/togglebar/LayoutSettingsHelper$'+('SwitchLayoutTask' if legacy else 'f')+';'
 method('desktop_editor',job,'onPostExecute','(Ljava/lang/Object;)V')
 check('desktop_editor',sum(t=='Ljava/lang/ref/WeakReference;' for t in d.get(job,{}).get('fields',{}).values())==1,'unique completion owner')
 if compact:
  field('desktop_editor',helper,'i','Z');field('desktop_editor','Lz5c;','a','Landroid/net/Uri;')
 else:
  method('desktop_editor',helper,'isInApplySwitchLayout','()Z');method('desktop_editor',helper,'setAddNewScreenQuantityWhenSwitchLayout','(I)V')
 page='Lcom/android/launcher/bean/WorkSpaceScreenData;' if legacy else ('Lf4c;' if compact else 'Lj3/d;')
 for a,b,k in [('mHotSeat','c','Z'),('mScreenRank','b','I'),('workspaceItems','d','Ljava/util/ArrayList;'),('appWidgets','e','Ljava/util/ArrayList;')]:field('desktop_editor',page,a if legacy else b,k)
 profile=p+'DeviceProfile;'
 for n in ['mConfig','mWorkspaceParam','mHotseatParam','mPageIndicatorParam']:check('desktop_geometry',bool(inherited(d,profile,n,'field')),n)
 config=inherited(d,profile,'mConfig','field');workspace=inherited(d,profile,'mWorkspaceParam','field');hotseat=inherited(d,profile,'mHotseatParam','field');indicator=inherited(d,profile,'mPageIndicatorParam','field')
 for a,b,k in [('widthPx','s','I'),('heightPx','t','I'),('insets','k','Landroid/graphics/Rect;')]:field('desktop_geometry',config,a if legacy else b,k)
 view=inherited(d,workspace,'mViewParam' if legacy else 'b','field')
 field('desktop_geometry',view,'mPadding' if legacy else 'a','Landroid/graphics/Rect;')
 for a,b in [('mWorkspaceHeightPx','c'),('mWorkspacePaddingBottomAdjustment','d')]:field('desktop_geometry',workspace,a if legacy else b,'I')
 field('desktop_geometry',hotseat,'hotseatBarSizePx' if legacy else 'n','I');field('desktop_geometry',indicator,'workspacePageIndicatorHeight' if legacy else 'd','I')
 method('desktop_geometry',hotseat,'getMarginBottom' if legacy else ('b' if compact else 'i'),'(Z)I' if compact else '()I')
 method('desktop_geometry',profile,'updateInsets','(Landroid/graphics/Rect;)V')
 for name in ['mContainerType','mCellWidth','mCellHeight','mCountX','mCountY']:field('desktop_cells',p+'CellLayout;',name,'I')
 method('desktop_cells',p+'CellLayout;','setCellDimensionsInner','(II)V')
 for name in ['getLayoutPaddingStart','getLayoutPaddingTop']:method('desktop_cells',p+'CellLayout;',name,'()I')
 method('desktop_cells',p+'CellLayout;','onMeasure','(II)V')
 method('desktop_cells',p+'CellLayout;','onLayout','(ZIIII)V')
 method('desktop_cells',p+'CellLayout;','getUnusedHorizontalSpace','()I')
 field('desktop_cells',p+'CellLayout;','mBorderSpace','Landroid/graphics/Point;')
 method('desktop_cells',p+'ShortcutAndWidgetContainer;','setupLp','(Landroid/view/View;)V')
 cell_params=p+'celllayout/CellLayoutLayoutParams;'
 check('desktop_cells',any(m['signature'].startswith('(II') and m['signature'].endswith(')V') for m in inherited(d,cell_params,'setup','method') or []),cell_params+'.setup with cell dimensions')
 for axis in ['x','y']:field('desktop_cells',p+'celllayout/CellLayoutLayoutParams;',axis,'I')
 field('dock_icon_size',p+'BubbleTextView;','mIconSize','I')
 field('dock_icon_size',p+'BubbleTextView;','mIcon','Landroid/graphics/drawable/Drawable;')
 method('dock_icon_size',p+'ShortcutAndWidgetContainer;','measureChild','(Landroid/view/View;)V',declared=True)
 method('dock_icon_size',p+'BubbleTextView;','applyCompoundDrawables','(Landroid/graphics/drawable/Drawable;)V')
 icon='Lto5;' if compact else 'Lcom/android/launcher/theme/LauncherIconConfig;'
 method('icon_size',icon,'b' if compact else 'calculateIconSizeByUxDesign','([I)I')
 field('icon_theme',icon,'D' if compact else 'sInstance',icon)
 field('icon_theme',icon,'q' if compact else 'mIconConfig','Lcom/oplus/uxicon/helper/IconConfig;')
 if not legacy:method('icon_theme',icon,'r' if compact else 'isDarkIconEnable','(Landroid/content/res/Configuration;)Z')
 for n in (['x','z','B'] if compact else ['update','updateIconConfigIfNecessary','updateSettingConfig']):method('icon_theme',icon,n)
 custom_animation_runners=all(any(m['name']==name for m in d.get(p+'anim/engine/factory/'+owner+';',{}).get('methods',[]))
  for owner,name in [('AppLaunchAnimRunner','onCreateAnimation'),('AppCloseAnimRunner','createAnimationInternal')])
 return {'families':groups,'errors':errors,'desktop_api':'16 named' if legacy else ('17.5 compact' if compact else '17.3'),
  'surface':'renderer' if modern else 'legacy','custom_animation_runners':custom_animation_runners}

def main():
 p=argparse.ArgumentParser();p.add_argument('cache',type=Path);p.add_argument('--output',type=Path,required=True);a=p.parse_args();results=[]
 for r in json.loads((a.cache/'summary.json').read_text(encoding='utf-8')):
  result=verify(json.loads((a.cache/(r['sha256']+'.json')).read_text()))
  results.append({'file':r['file'],'sha256':r['sha256'],**result});print(r['file'],result,flush=True)
 a.output.write_text(json.dumps(results,indent=2,ensure_ascii=False),encoding='utf-8')
 raise SystemExit(any(r['errors'] for r in results))
if __name__=='__main__':main()
