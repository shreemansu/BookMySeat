package com.bms.booking.lock;

import com.bms.shared.exceptions.ConflictException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

@Component
public class SeatLockManager {

    private static final int STRIPE_COUNT=4096;
    private final ReentrantLock[] lockStripes;


    public SeatLockManager() {
        this.lockStripes=new ReentrantLock[STRIPE_COUNT];
        for(int i=0;i<STRIPE_COUNT;i++){
            this.lockStripes[i]=new ReentrantLock();
        }
    }

    public <T> T executeWithSeatLocks(Long showId, List<String> seatNumbers, Duration waitTimeout, Supplier<T> action){
        List<Integer> stripeIndices=seatNumbers.stream()
                .map(seat->stripeIndex(showId,seat))
                .sorted()
                .distinct()
                .toList();

        List<ReentrantLock> acquired=new ArrayList<>(stripeIndices.size());
        long timeoutMS=Math.max(0L,waitTimeout.toMillis());

        try {
            for(int index:stripeIndices){
                ReentrantLock lock=lockStripes[index];
                if(!lock.tryLock(timeoutMS, TimeUnit.MILLISECONDS)){
                    throw new ConflictException("Selected seats are currently being locked by another request. Please try again.");
                }
                acquired.add(lock);
            }
            return action.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConflictException("Interrupted while acquiring seat lock", e);
        }finally {
            for(int i=acquired.size()-1;i>=0;i--){
                acquired.get(i).unlock();
            }
        }
    }

    private int stripeIndex(Long showId,String seatNumber){
        String key=showId+":"+seatNumber.trim().toLowerCase();
        return Math.floorMod(key.hashCode(),STRIPE_COUNT);
    }
}
