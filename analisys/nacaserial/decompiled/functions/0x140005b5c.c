// rea decompile_all
// name: QtPrivate::QFunctorSlotObject<SerialWindow::showFolder(DigiRomFolder_const&)::{lambda()#3},0,QtPrivate::List<>,void>::QFunctorSlotObject
// address: 0x140005b5c
// body: available
// range: 0x140005b5c-0x140005ba1 inclusive
// non_contiguous: false
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


/* QtPrivate::QFunctorSlotObject<SerialWindow::showFolder(DigiRomFolder const&)::{lambda()#3}, 0,
   QtPrivate::List<>, void>::QFunctorSlotObject(SerialWindow::showFolder(DigiRomFolder
   const&)::{lambda()#3}) */

void __thiscall
QtPrivate::
QFunctorSlotObject<SerialWindow::showFolder(DigiRomFolder_const&)::{lambda()#3},0,QtPrivate::List<>,void>
::QFunctorSlotObject
          (QFunctorSlotObject<SerialWindow::showFolder(DigiRomFolder_const&)::_lambda()_3_,0,QtPrivate::List<>,void>
           *this,_lambda___3_ *param_2)

{
  QSlotObjectBase::QSlotObjectBase((QSlotObjectBase *)this,impl);
  SerialWindow::showFolder(DigiRomFolder_const&)::{lambda()#3}::DigiRomFolder
            ((_lambda___3_ *)(this + 0x10),param_2);
  return;
}

