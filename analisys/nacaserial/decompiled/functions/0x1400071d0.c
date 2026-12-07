// rea decompile_all
// name: easy_connection
// address: 0x1400071d0
// body: available
// range: 0x1400071d0-0x140007200 inclusive
// range: 0x140007208-0x14000721d inclusive
// range: 0x140007220-0x140007229 inclusive
// range: 0x140007230-0x140007244 inclusive
// non_contiguous: true
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


undefined8 easy_connection(longlong param_1)

{
  longlong lVar1;
  
  if (param_1 == 0) {
    return 0x2b;
  }
  if ((*(byte *)(param_1 + 0x548) & 1) == 0) {
    Curl_failf(param_1,"CONNECT_ONLY is required");
  }
  else {
    lVar1 = Curl_getconnectinfo();
    if (lVar1 != -1) {
      return 0;
    }
    Curl_failf(param_1,"Failed to get last socket used for connection #%lld",
               *(undefined8 *)(param_1 + 0xa78));
  }
  return 1;
}

