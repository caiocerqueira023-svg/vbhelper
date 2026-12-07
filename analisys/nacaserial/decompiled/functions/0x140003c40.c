// rea decompile_all
// name: SerialWorker::start
// address: 0x140003c40
// body: available
// range: 0x140003c40-0x140003d2f inclusive
// non_contiguous: false
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


/* SerialWorker::start() */

void __thiscall SerialWorker::start(SerialWorker *this)

{
  bool bVar1;
  char cVar2;
  QThread *this_00;
  char local_118 [268];
  int local_c;
  
  do {
    this_00 = (QThread *)QThread::currentThread();
    cVar2 = QThread::isInterruptionRequested(this_00);
    if (cVar2 == '\x01') {
      return;
    }
    if (*(longlong *)(this + 0x10) == 0) {
LAB_140003c86:
      bVar1 = true;
    }
    else {
      cVar2 = serialib::isDeviceOpen(*(serialib **)(this + 0x10));
      if (cVar2 != '\x01') goto LAB_140003c86;
      bVar1 = false;
    }
    if (bVar1) {
      QThread::msleep(100);
    }
    else {
      local_c = serialib::readBytes(*(void **)(this + 0x10),(uint)local_118,0x100,100);
      if (local_c < 0) {
        QThread::msleep(100);
      }
      else if (0 < local_c) {
        processReceivedBuffer(this,local_118,local_c);
      }
    }
  } while( true );
}

