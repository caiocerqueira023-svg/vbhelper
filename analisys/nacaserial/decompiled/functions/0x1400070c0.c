// rea decompile_all
// name: global_init
// address: 0x1400070c0
// body: available
// range: 0x1400070c0-0x140007197 inclusive
// range: 0x1400071a0-0x1400071bd inclusive
// range: 0x1400071c0-0x1400071ce inclusive
// non_contiguous: true
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


undefined8 global_init(uint param_1,char param_2)

{
  int iVar1;
  WSADATA local_1a8;
  
  if (initialized != 0) {
    initialized = initialized + 1;
    return 0;
  }
  if (param_2 != '\0') {
    Curl_cmalloc = malloc;
    Curl_cfree = free;
    Curl_crealloc = realloc;
    Curl_cstrdup = _strdup_exref;
    Curl_ccalloc = calloc;
  }
  initialized = initialized + 1;
  curlx_verify_windows_init();
  curlx_now_init();
  iVar1 = Curl_trc_init();
  if ((iVar1 == 0) && (iVar1 = Curl_sspi_global_init(), iVar1 == 0)) {
    if ((param_1 & 2) != 0) {
      iVar1 = WSAStartup(0x202,&local_1a8);
      if (iVar1 != 0) goto LAB_1400071a0;
      winsock_initialized = '\x01';
    }
    iVar1 = Curl_ssl_init();
    if ((((iVar1 != 0) && (iVar1 = Curl_hash_global_init(), iVar1 == 0)) &&
        (iVar1 = Curl_async_global_init(), iVar1 == 0)) && (iVar1 = Curl_ssh_init(), iVar1 == 0)) {
      return 0;
    }
  }
LAB_1400071a0:
  if (winsock_initialized != '\0') {
    WSACleanup();
    winsock_initialized = '\0';
  }
  initialized = initialized + -1;
  return 2;
}

