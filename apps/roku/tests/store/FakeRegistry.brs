' In-memory Registry adapter for tests. Same method set as AnaloStore_createRegistryAdapter().
' Models the part of the platform that matters here: writes are only durable after flush(). restart() returns a new
' adapter that sees only what was flushed, like relaunching the app. capacity (bytes of key+value, 0 = unlimited)
' makes write() fail the way a full Registry does.

function AnaloFake_new(capacity = 0 as Integer) as Object
    f = { data: [], committed: [], capacity: capacity, flushes: 0, writes: 0 }
    f.find = function(list as Object, name as String) as Integer
        for i = 0 to list.Count() - 1
            if list[i].name = name then return i
        end for
        return -1
    end function
    f.size = function() as Integer
        total = 0
        for each s in m.data
            for each k in s.keys
                total = total + Len(k) + Len(s.values[k])
            end for
        end for
        return total
    end function
    f.read = function(section as String, key as String) as Dynamic
        i = m.find(m.data, section)
        if i < 0 then return invalid
        s = m.data[i]
        for each k in s.keys
            if k = key then return s.values[k]
        end for
        return invalid
    end function
    f.write = function(section as String, key as String, value as String) as Boolean
        if m.capacity > 0 and m.size() + Len(key) + Len(value) > m.capacity then return false
        m.writes = m.writes + 1
        i = m.find(m.data, section)
        if i < 0
            m.data.Push({ name: section, keys: [], values: {} })
            i = m.data.Count() - 1
        end if
        s = m.data[i]
        exists = false
        for each k in s.keys
            if k = key then exists = true
        end for
        if not exists then s.keys.Push(key)
        s.values[key] = value
        return true
    end function
    f.delete = function(section as String, key as String) as Boolean
        i = m.find(m.data, section)
        if i < 0 then return false
        s = m.data[i]
        keys = []
        found = false
        for each k in s.keys
            if k = key
                found = true
            else
                keys.Push(k)
            end if
        end for
        s.keys = keys
        s.values.Delete(key)
        if keys.Count() = 0 then m.data.Delete(i)
        return found
    end function
    f.deleteSection = function(section as String) as Boolean
        i = m.find(m.data, section)
        if i < 0 then return false
        m.data.Delete(i)
        return true
    end function
    f.keys = function(section as String) as Object
        i = m.find(m.data, section)
        out = []
        if i < 0 then return out
        for each k in m.data[i].keys
            out.Push(k)
        end for
        return out
    end function
    f.sections = function() as Object
        out = []
        for each s in m.data
            out.Push(s.name)
        end for
        return out
    end function
    f.flush = function() as Boolean
        m.flushes = m.flushes + 1
        m.committed = m.snapshot(m.data)
        return true
    end function
    f.snapshot = function(list as Object) as Object
        out = []
        for each s in list
            copy = { name: s.name, keys: [], values: {} }
            for each k in s.keys
                copy.keys.Push(k)
                copy.values[k] = s.values[k]
            end for
            out.Push(copy)
        end for
        return out
    end function
    f.spaceAvailable = function() as Integer
        return -1
    end function
    f.restart = function() as Object
        r = AnaloFake_new(m.capacity)
        r.data = m.snapshot(m.committed)
        r.committed = m.snapshot(m.committed)
        return r
    end function
    return f
end function
