' ANALO Roku store: Registry adapter (stream S3).
'
' The store never touches roRegistry directly. It talks to an "adapter", a plain associative array with these
' methods, so tests can use an in-memory fake:
'
'   read(section as String, key as String) as Dynamic         String, or invalid when the key is absent
'   write(section, key, value as String) as Boolean           false when the platform refuses (no space)
'   delete(section, key) as Boolean
'   deleteSection(section) as Boolean
'   keys(section) as Object                                   roArray of key names (empty when no section)
'   sections() as Object                                      roArray of section names
'   flush() as Boolean                                        makes pending writes durable (transactional)
'   spaceAvailable() as Integer                               platform free space in bytes, -1 when unknown
'
' Section objects are created per call on purpose: BrightScript associative arrays are case-insensitive, so
' caching sections by name could merge two different sections.
function AnaloStore_createRegistryAdapter() as Object
    adapter = {}
    adapter.read = function(section as String, key as String) as Dynamic
        s = CreateObject("roRegistrySection", section)
        if not s.Exists(key) then return invalid
        return s.Read(key)
    end function
    adapter.write = function(section as String, key as String, value as String) as Boolean
        s = CreateObject("roRegistrySection", section)
        return s.Write(key, value)
    end function
    adapter.delete = function(section as String, key as String) as Boolean
        s = CreateObject("roRegistrySection", section)
        return s.Delete(key)
    end function
    adapter.deleteSection = function(section as String) as Boolean
        reg = CreateObject("roRegistry")
        return reg.Delete(section)
    end function
    adapter.keys = function(section as String) as Object
        s = CreateObject("roRegistrySection", section)
        return s.GetKeyList()
    end function
    adapter.sections = function() as Object
        reg = CreateObject("roRegistry")
        return reg.GetSectionList()
    end function
    adapter.flush = function() as Boolean
        reg = CreateObject("roRegistry")
        return reg.Flush()
    end function
    adapter.spaceAvailable = function() as Integer
        reg = CreateObject("roRegistry")
        return reg.GetSpaceAvailable()
    end function
    return adapter
end function
