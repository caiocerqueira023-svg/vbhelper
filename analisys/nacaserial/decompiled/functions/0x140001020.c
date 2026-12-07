// rea decompile_all
// name: __tmainCRTStartup
// address: 0x140001020
// body: available
// range: 0x140001020-0x14000104c inclusive
// range: 0x140001050-0x140001101 inclusive
// range: 0x140001108-0x140001112 inclusive
// range: 0x140001118-0x140001126 inclusive
// range: 0x140001130-0x140001139 inclusive
// range: 0x140001140-0x14000131b inclusive
// range: 0x140001320-0x140001376 inclusive
// range: 0x140001380-0x14000141f inclusive
// non_contiguous: true
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Ghidra Listing reports a terminal call at 0x1400013f8 to 0x140383e30 abort (external=false, thunk=true, hasNoReturn=true); fallthrough is excluded by Ghidra's flow model. This records Ghidra's FunctionManager flag, not an independent verification that the callee cannot return.; Ghidra Listing reports a terminal call at 0x140001409 to 0x140383e78 exit (external=false, thunk=true, hasNoReturn=true); fallthrough is excluded by Ghidra's flow model. This records Ghidra's FunctionManager flag, not an independent verification that the callee cannot return.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


/* WARNING: Removing unreachable block (ram,0x0001400013d9) */
/* WARNING: Removing unreachable block (ram,0x0001400013e3) */

int __tmainCRTStartup(void)

{
  char **ppcVar1;
  longlong lVar2;
  int iVar3;
  int iVar4;
  int extraout_EAX;
  undefined8 *puVar5;
  FILE *_File;
  undefined4 *puVar6;
  char **ppcVar7;
  size_t sVar8;
  char *_Dst;
  char **ppcVar9;
  longlong lVar10;
  longlong lVar11;
  longlong unaff_GS_OFFSET;
  bool bVar12;
  undefined4 local_4c [3];
  
  lVar11 = *(longlong *)(*(longlong *)(unaff_GS_OFFSET + 0x30) + 8);
  while( true ) {
    lVar10 = 0;
    LOCK();
    bVar12 = __native_startup_lock == 0;
    lVar2 = lVar11;
    if (!bVar12) {
      lVar10 = __native_startup_lock;
      lVar2 = __native_startup_lock;
    }
    __native_startup_lock = lVar2;
    UNLOCK();
    if (bVar12) {
      bVar12 = false;
      goto LAB_14000106c;
    }
    if (lVar11 == lVar10) break;
    Sleep(1000);
  }
  bVar12 = true;
LAB_14000106c:
  if (__native_startup_state == 1) {
    _amsg_exit(0x1f);
    __mingw_app_type = 1;
    iVar3 = __tmainCRTStartup();
    return iVar3;
  }
  if (__native_startup_state == 0) {
    __native_startup_state = 1;
    _File = (FILE *)__acrt_iob_func(2);
    setvbuf(_File,(char *)0x0,4,0);
    iVar3 = _crt_atexit(safe_flush);
    if (iVar3 != 0) {
                    /* WARNING: Subroutine does not return */
      abort();
    }
    _pei386_runtime_relocator();
    __mingw_oldexcpt_handler = SetUnhandledExceptionFilter(_gnu_exception_handler);
    mingw_set_invalid_parameter_handler(FUN_140001000);
    _text();
    __mingw_initltsdrot_force = 1;
    __mingw_initltsdyn_force = 1;
    __mingw_initltssuo_force = 1;
    managedapp = 0;
    if (__mingw_app_type != 0) goto LAB_140001368;
    __set_app_type(1);
    do {
      puVar6 = (undefined4 *)__p__fmode();
      *puVar6 = _fmode;
      puVar6 = (undefined4 *)__p__commode();
      *puVar6 = _commode;
      iVar3 = _text();
      if (-1 < iVar3) {
        if (_MINGW_INSTALL_DEBUG_MATHERR == 1) {
          __mingw_setusermatherr(_text);
        }
        if (__globallocalestatus == -1) {
          _configthreadlocale(-1);
        }
        iVar3 = _initterm_e(&___crt_xi_start__,&__xi_z);
        if (iVar3 != 0) goto LAB_1400013fd;
        local_4c[0] = _newmode;
        iVar4 = __getmainargs(&argc,&argv,&envp,_dowildcard,local_4c);
        iVar3 = argc;
        if (-1 < iVar4) {
          lVar11 = (longlong)argc;
          ppcVar7 = malloc((longlong)(argc + 1) << 3);
          ppcVar1 = argv;
          if (ppcVar7 != (char **)0x0) {
            ppcVar9 = ppcVar7;
            if (iVar3 < 1) {
LAB_140001387:
              *ppcVar9 = (char *)0x0;
              argv = ppcVar7;
              _initterm(&__xc_a,&__xc_z);
              __main();
              __native_startup_state = 2;
              goto LAB_140001094;
            }
            lVar10 = 1;
            while( true ) {
              sVar8 = strlen(ppcVar1[lVar10 + -1]);
              _Dst = malloc(sVar8 + 1);
              ppcVar7[lVar10 + -1] = _Dst;
              if (_Dst == (char *)0x0) break;
              memcpy(_Dst,ppcVar1[lVar10 + -1],sVar8 + 1);
              if (lVar10 == lVar11) {
                ppcVar9 = ppcVar7 + (int)lVar10;
                goto LAB_140001387;
              }
              lVar10 = lVar10 + 1;
            }
          }
        }
      }
      _amsg_exit(8);
LAB_140001368:
      __set_app_type(2);
    } while( true );
  }
  has_cctor = 1;
LAB_140001094:
  if (!bVar12) {
    LOCK();
    __native_startup_lock = 0;
    UNLOCK();
  }
  tls_callback_0(0,2,0);
  puVar5 = (undefined8 *)__p___initenv();
  iVar3 = argc;
  ppcVar1 = envp;
  *puVar5 = envp;
  iVar3 = main(iVar3,argv,ppcVar1);
  if (managedapp != 0) {
    if (has_cctor == 0) {
      _cexit();
    }
    return iVar3;
  }
LAB_140001407:
                    /* WARNING: Subroutine does not return */
  exit(iVar3);
LAB_1400013fd:
  _amsg_exit(10);
  iVar3 = extraout_EAX;
  goto LAB_140001407;
}

