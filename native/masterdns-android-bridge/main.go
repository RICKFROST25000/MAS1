package main

/*
#include <stdint.h>
*/
import "C"

import (
	"context"
	"sync"
	"sync/atomic"
	"time"

	"masterdnsvpn-go/internal/client"
	"masterdnsvpn-go/internal/config"
)

var (
	engineMu     sync.Mutex
	engineCancel context.CancelFunc
	engineDone   chan struct{}
	engineLive   atomic.Bool
)

//export MasterDnsStart
func MasterDnsStart(configPath *C.char, logPath *C.char) C.int {
	if configPath == nil {
		return -1
	}

	engineMu.Lock()
	defer engineMu.Unlock()

	if engineLive.Load() {
		return 1
	}

	logFile := ""
	if logPath != nil {
		logFile = C.GoString(logPath)
	}
	app, err := client.Bootstrap(C.GoString(configPath), logFile, config.ClientConfigOverrides{})
	if err != nil {
		return -2
	}

	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan struct{})
	engineCancel = cancel
	engineDone = done
	engineLive.Store(true)

	go func() {
		_ = app.Run(ctx)
		engineMu.Lock()
		if engineDone == done {
			engineCancel = nil
			engineDone = nil
		}
		engineLive.Store(false)
		engineMu.Unlock()
		close(done)
	}()

	return 0
}

//export MasterDnsStop
func MasterDnsStop() C.int {
	engineMu.Lock()
	cancel := engineCancel
	done := engineDone
	engineMu.Unlock()

	if done == nil {
		return 0
	}
	if cancel != nil {
		cancel()
	}

	select {
	case <-done:
		return 0
	case <-time.After(12 * time.Second):
		return -1
	}
}

//export MasterDnsIsRunning
func MasterDnsIsRunning() C.int {
	if engineLive.Load() {
		return 1
	}
	return 0
}

func main() {}
